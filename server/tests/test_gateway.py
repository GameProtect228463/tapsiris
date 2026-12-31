import io
import json
import tempfile
import unittest

from server.gateway import Gateway


class AccessTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.profile = dict(org="college", uid="1", revision=1, active=True, login="a",
                            role="student", groupId="A", groupName="A", fullName="A", department="",
                            permissions=["schedule.read"], groups=["A"])
        self.license = {"id": 1, "org": "college", "status": "active", "from": 1, "until": 4102444800}
        self.claims = dict(iss="accounts.google.com", sub="linked", aud="web", exp=4102444800,
                           hd="school.invalid", email_verified=True)
        self.api = Gateway(tmp.name+"/db", "college", self.onec, lambda org: self.license,
                           "web", "school.invalid", self.verify)
        self.login = {"login": "a", "password": "fixture"}

    def onec(self, request):
        action = request["action"]
        if action == "password" and request["password"] != "fixture":
            raise PermissionError()
        if action == "findLinked" and request["sub"] != "linked":
            raise PermissionError()
        if action == "execute":
            return ["ok"]
        return self.profile

    def verify(self, token, audience):
        if token != "signed":
            raise PermissionError()
        return self.claims

    def test_google(self):
        self.claims.update(self.api.handle("/auth/nonce", {}))
        good = self.claims.copy()
        for key, bad in dict(iss="fake", aud="fake", exp=0, hd="other", email_verified=False).items():
            self.claims = dict(good, **{key: bad})
            self.assertRaises(PermissionError, self.api.handle, "/auth/google", {"idToken": "signed"})
        self.claims = good
        self.assertRaises(PermissionError, self.api.handle, "/auth/google", {"idToken": "fake"})
        self.assertEqual(self.api.handle("/auth/google", {"idToken": "signed"})["role"], "student")
        self.assertRaises(PermissionError, self.api.handle, "/auth/google", {"idToken": "signed"})
        self.claims.update(self.api.handle("/auth/nonce", {}), sub="unlinked")
        self.assertRaises(PermissionError, self.api.handle, "/auth/google", {"idToken": "signed"})

    def test_scope(self):
        for body in [dict(self.login, password="wrong"), dict(self.login, role="admin"),
                     dict(self.login, tenantId="other")]:
            self.assertRaises(PermissionError, self.api.handle, "/auth/login", body)
        token = self.api.handle("/auth/login", self.login)["accessToken"]
        self.assertEqual(self.api.handle("/schedule", {"groupId": "A"}, token, method="GET"), ["ok"])
        self.assertRaises(PermissionError, self.api.handle, "/schedule", {"groupId": "B"}, token, method="GET")
        self.assertRaises(PermissionError, self.api.handle, "/grades", {"groupId": "A"}, token)
        self.profile["revision"] += 1
        self.assertRaises(PermissionError, self.api.handle, "/me", {}, token, method="GET")

    def test_rotation(self):
        old = self.api.handle("/auth/login", self.login)
        body = {"refreshToken": old["refreshToken"]}
        new = self.api.handle("/auth/refresh", body)
        self.assertRaises(PermissionError, self.api.handle, "/auth/refresh", body)
        self.assertRaises(PermissionError, self.api.handle, "/me", {}, old["accessToken"], method="GET")
        self.api.handle("/auth/logout", {"refreshToken": new["refreshToken"]})
        self.assertRaises(PermissionError, self.api.handle, "/me", {}, new["accessToken"], method="GET")

    def test_license(self):
        tokens = self.api.handle("/auth/login", self.login)
        for obj, key, value in [(self.license, "until", 1), (self.license, "status", "revoked"),
                                (self.license, "org", "other"), (self.profile, "active", False)]:
            old, obj[key] = obj[key], value
            self.assertRaises(PermissionError, self.api.handle, "/auth/login", self.login)
            self.assertRaises(PermissionError, self.api.handle, "/me", {}, tokens["accessToken"], method="GET")
            self.assertRaises(PermissionError, self.api.handle, "/auth/refresh", {"refreshToken": tokens["refreshToken"]})
            obj[key] = old

    def test_http(self):
        for protocol, path, expected in [("https", "/auth/login", "200"), ("http", "/auth/login", "403"),
                                          ("https", "/register", "403")]:
            b = json.dumps(self.login).encode()
            env = {"wsgi.url_scheme": protocol, "CONTENT_LENGTH": len(b), "REQUEST_METHOD": "POST",
                   "PATH_INFO": path, "REMOTE_ADDR": "local", "wsgi.input": io.BytesIO(b)}
            self.api(env, lambda status, headers: self.assertTrue(status.startswith(expected)))
