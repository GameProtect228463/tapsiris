"""Single institution per deployment. Private services are reached only via mTLS."""
import hashlib
import json
import os
import secrets
import sqlite3
import time
from pathlib import Path
from contextlib import closing
from urllib.parse import parse_qsl


class LicenseDenied(PermissionError):
    pass


class Conflict(Exception):
    pass


def require(condition):
    if not condition:
        raise PermissionError()


def digest(value):
    return hashlib.sha256(value.encode()).hexdigest()


def private(url, data, auth=None):
    import requests
    require(url.startswith("https://"))
    response = requests.post(url, json=data, auth=auth, timeout=6, allow_redirects=False,
                             cert=(os.environ["CLIENT_CERT"], os.environ["CLIENT_KEY"]))
    if response.status_code == 409:
        raise Conflict()
    if response.status_code in (401, 403):
        raise PermissionError()
    if response.status_code != 200:
        raise ConnectionError()
    return response.json()


def verify_google(token, audience):
    from google.auth.transport.requests import Request
    from google.oauth2.id_token import verify_oauth2_token
    require(audience)
    try:
        return verify_oauth2_token(token, Request(), audience)
    except ValueError as exc:
        raise PermissionError() from exc


SCHEMA = """
CREATE TABLE IF NOT EXISTS deployment(id INTEGER PRIMARY KEY CHECK(id=1), org TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS sessions(
 access TEXT PRIMARY KEY, refresh TEXT UNIQUE, uid TEXT, revision INTEGER,
 expires INTEGER, deadline INTEGER);
CREATE TABLE IF NOT EXISTS challenges(hash TEXT PRIMARY KEY, expires INTEGER);
CREATE TABLE IF NOT EXISTS events(at INTEGER, peer TEXT, path TEXT, uid TEXT, success INTEGER);
CREATE INDEX IF NOT EXISTS by_peer ON events(peer,at);
"""
READ = {"/groups", "/schedule", "/bells", "/notifications", "/me", "/license/status",
        "/journals", "/reports", "/lesson-plans", "/assignments", "/exams", "/attempts"}
WRITE = {
    "/schedule/lesson": "schedule.write", "/schedule/change-room": "schedule.write",
    "/schedule/delete-lesson": "schedule.write", "/schedule/replacement": "schedule.write",
    "/schedule/delay-notice": "absence", "/groups": "groups.write",
    "/groups/delete": "groups.write", "/grades": "grade", "/reports": "report",
    "/grade-corrections": "correct", "/lessons": "teach", "/lesson-plans": "plan",
    "/assignments": "teach", "/exams": "teach", "/attempts": "take"
}


class Gateway:
    def __init__(self, db, org, onec, registry, audience="", domain="", verify=verify_google):
        self.db, self.org, self.onec, self.registry = db, org, onec, registry
        self.audience, self.domain, self.verify = audience, domain, verify
        require(org)
        with closing(sqlite3.connect(db)) as con:
            con.executescript(SCHEMA)
            with con:
                con.execute("INSERT OR IGNORE INTO deployment VALUES(1,?)", (org,))
                require(con.execute("SELECT org FROM deployment").fetchone()[0] == org)

    def license(self, now):
        item = self.registry(self.org)
        require(item["org"] == self.org and item["status"] == "active"
                and item["from"] <= now < item["until"] and item["id"])

    def identity(self, db, token, now):
        require(self.audience)
        claims = self.verify(token, self.audience)
        require(claims["iss"] in ("accounts.google.com", "https://accounts.google.com")
                and claims["aud"] == self.audience and claims["exp"] > now
                and claims["email_verified"] is True and claims["sub"]
                and (not self.domain or claims.get("hd") == self.domain))
        with db:
            require(db.execute("DELETE FROM challenges WHERE hash=? AND expires>?",
                               (digest(claims["nonce"]), now)).rowcount == 1)
        return dict(issuer="https://accounts.google.com", sub=claims["sub"])

    def handle(self, path, data, bearer="", peer="local", method="POST"):
        now = int(time.time())
        auth = path in {"/auth/"+name for name in
                        ("login", "nonce", "google", "google/link", "refresh", "logout")}
        require((method == "POST" and (auth or path in WRITE)) or
                (method == "GET" and path in READ))
        with closing(sqlite3.connect(self.db, timeout=10)) as db:
            db.row_factory = sqlite3.Row
            uid, success = None, False
            try:
                if auth and path not in ("/auth/logout", "/auth/refresh"):
                    with db:
                        db.execute("BEGIN IMMEDIATE")
                        count = db.execute("SELECT count(*) FROM events WHERE peer=? AND at>? AND success=-1",
                                           (peer, now-60)).fetchone()[0]
                        require(count < 30)
                        db.execute("INSERT INTO events VALUES(?,?,?,NULL,-1)", (now, peer, path))
                        db.execute("DELETE FROM challenges WHERE expires<=?", (now,))
                        db.execute("DELETE FROM sessions WHERE deadline<=?", (now,))
                require(not {"role", "org", "tenantId", "permissions", "uid"} & data.keys())
                result, uid = self.route(db, method, path, data, bearer, now)
                success = True
                return result
            finally:
                with db:
                    db.execute("INSERT INTO events VALUES(?,?,?,?,?)", (now, peer, path, uid, success))

    def route(self, db, method, path, body, bearer, now):
        if path == "/auth/logout":
            with db:
                db.execute("DELETE FROM sessions WHERE refresh=?", (digest(body["refreshToken"]),))
            return {}, None
        try:
            self.license(now)
        except (PermissionError, KeyError, TypeError) as exc:
            raise LicenseDenied() from exc
        if path == "/auth/nonce":
            nonce = secrets.token_urlsafe(32)
            with db:
                db.execute("INSERT INTO challenges VALUES(?,?)", (digest(nonce), now+180))
            return {"nonce": nonce}, None

        def call(action, **fields):
            return self.onec({"org": self.org, "action": action, **fields})

        session = None
        refresh = path == "/auth/refresh"
        if path == "/auth/login":
            require(body["login"] and body["password"])
            profile = call("password", login=body["login"], password=body["password"])
        elif path == "/auth/google":
            profile = call("findLinked", **self.identity(db, body["idToken"], now))
        else:
            if refresh:
                session = db.execute("SELECT * FROM sessions WHERE refresh=? AND deadline>?",
                                     (digest(body["refreshToken"]), now)).fetchone()
            else:
                session = db.execute("SELECT * FROM sessions WHERE access=? AND expires>?",
                                     (digest(bearer), now)).fetchone()
            require(session)
            profile = call("profile", uid=session["uid"])
            require((profile["uid"], profile["revision"]) == (session["uid"], session["revision"]))
        require(profile["org"] == self.org and profile["active"] is True)
        uid = profile["uid"]
        public = {k: profile[k] for k in ("login", "role", "groupId", "groupName", "fullName", "department")}
        if session and not refresh:
            if path == "/me":
                return public, uid
            if path == "/license/status":
                return {"active": True}, uid
            if path == "/auth/google/link":
                return call("linkUnique", uid=uid, revision=profile["revision"],
                            **self.identity(db, body["idToken"], now)), uid
            permission = WRITE[path] if method == "POST" else path[1:]+".read"
            if path == "/grade-corrections":
                permission = "grade" if body.get("action") == "CORRECT" else "review"
            require(permission in profile["permissions"])
            if path not in ("/groups", "/groups/delete", "/bells", "/notifications"):
                require(body.get("groupId") in profile["groups"])
            # 1C rechecks revision, object ownership, teacher assignments and student scope atomically.
            return call("execute", uid=uid, revision=profile["revision"], method=method,
                        path=path, data=body), uid

        access, renewal = secrets.token_urlsafe(32), secrets.token_urlsafe(48)
        deadline = session["deadline"] if refresh else now+86400*14
        ttl = min(600, deadline-now)
        with db:
            if refresh:
                require(db.execute("DELETE FROM sessions WHERE refresh=?", (session["refresh"],)).rowcount)
            db.execute("INSERT INTO sessions VALUES(?,?,?,?,?,?)",
                       (digest(access), digest(renewal), uid, profile["revision"], now+ttl, deadline))
        return dict(public, accessToken=access, refreshToken=renewal, expiresIn=ttl), uid

    def __call__(self, env, start):
        try:
            require(env["wsgi.url_scheme"] == "https")
            n = int(env.get("CONTENT_LENGTH") or 0)
            require(0 <= n <= 1048576)
            method = env["REQUEST_METHOD"]
            data = (dict(parse_qsl(env["QUERY_STRING"])) if method == "GET"
                    else json.loads(env["wsgi.input"].read(n)))
            if not isinstance(data, dict):
                raise ValueError()
            token = env.get("HTTP_AUTHORIZATION", "")
            result = self.handle(env["PATH_INFO"], data, token[7:] if token.startswith("Bearer ") else "",
                                 env["REMOTE_ADDR"], method)
            status = "200 OK"
        except LicenseDenied:
            status, result = "402 Payment Required", {"error": "license_unconfirmed"}
        except Conflict:
            status, result = "409 Conflict", {"error": "version_conflict"}
        except PermissionError:
            status, result = "403 Forbidden", {"error": "access_denied"}
        except (KeyError, TypeError, ValueError, AttributeError):
            status, result = "400 Bad Request", {"error": "invalid_request"}
        except Exception:
            status, result = "503 Service Unavailable", {"error": "unavailable"}
        start(status, [("Content-Type", "application/json"), ("Cache-Control", "no-store")])
        return [json.dumps(result).encode()]


def onec(payload):
    from argon2 import PasswordHasher
    from argon2.exceptions import VerificationError, InvalidHashError
    password = payload.pop("password", None)
    secret = Path(os.environ["ONEC_SECRET_FILE"]).read_text().rstrip("\n")
    result = private(os.environ["ONEC_URL"], payload, (os.environ["ONEC_SERVICE"], secret))
    if payload["action"] == "password":
        encoded = result.pop("passwordHash", "")
        require(encoded.startswith("$argon2id$") and isinstance(password, str))
        try:
            PasswordHasher().verify(encoded, password)
        except (VerificationError, InvalidHashError) as exc:
            raise PermissionError() from exc
    return result


def create():
    return Gateway(os.environ["SESSION_DB"], os.environ["ORG"],
                   onec,
                   lambda org: private(os.environ["REGISTRY_URL"], {"org": org}),
                   os.getenv("GOOGLE_CLIENT_ID"), os.getenv("GOOGLE_DOMAIN"))
