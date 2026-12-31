"""Run separately under HyperX control. Only the CLI can change grants."""
import argparse
import json
import os
import sqlite3
from contextlib import closing


def issue(path, org, license_id, start, end, status, actor):
    if not (org and license_id and actor and 0 <= start < end and status in ("active", "revoked")):
        raise ValueError()
    with closing(sqlite3.connect(path)) as db, db:
        db.executescript("""
        CREATE TABLE IF NOT EXISTS grants(id TEXT PRIMARY KEY, org TEXT UNIQUE);
        CREATE TABLE IF NOT EXISTS history(seq INTEGER PRIMARY KEY, id TEXT, start INTEGER,
          end INTEGER, status TEXT, actor TEXT, at TEXT DEFAULT CURRENT_TIMESTAMP);
        """)
        db.execute("BEGIN IMMEDIATE")
        db.execute("INSERT OR IGNORE INTO grants VALUES(?,?)", (license_id, org))
        if not db.execute("SELECT 1 FROM grants WHERE org=? AND id=?", (org, license_id)).fetchone():
            raise ValueError("License belongs to another deployment")
        db.execute("INSERT INTO history(id,start,end,status,actor) VALUES(?,?,?,?,?)",
                   (license_id, start, end, status, actor))


def lookup(path, org):
    with closing(sqlite3.connect(f"file:{path}?mode=ro", uri=True)) as db:
        row = db.execute("""SELECT g.id,org,start,end,status,seq FROM grants g
            JOIN history h ON g.id=h.id WHERE org=? ORDER BY seq DESC LIMIT 1""", (org,)).fetchone()
        if not row:
            raise PermissionError()
        return dict(zip(("id", "org", "from", "until", "status", "version"), row))


def application(env, start):
    try:
        size = int(env.get("CONTENT_LENGTH") or 0)
        if env["wsgi.url_scheme"] != "https" or env["REQUEST_METHOD"] != "POST" or not 0 < size < 4096:
            raise PermissionError()
        data = json.loads(env["wsgi.input"].read(size))
        item = lookup(os.environ["REGISTRY_DB"], data["org"])
    except (ValueError, TypeError, KeyError, PermissionError):
        start("403 Forbidden", [])
        return [b""]
    start("200 OK", [("Content-Type", "application/json"), ("Cache-Control", "no-store")])
    return [json.dumps(item).encode()]


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    for field in ("org", "license_id", "status", "actor"):
        parser.add_argument(field)
    for field in ("start", "end"):
        parser.add_argument(field, type=int)
    issue(os.environ["REGISTRY_DB"], **vars(parser.parse_args()))
