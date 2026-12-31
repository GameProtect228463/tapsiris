"""No external request. Use the installed verifier against an ephemeral test certificate."""
import datetime as dt
import time
import unittest
from unittest.mock import patch

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from google.auth import crypt, jwt

from server.gateway import verify_google


class SignatureTests(unittest.TestCase):
    def test_verifier(self):
        key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        name = x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, "fixture.invalid")])
        now = dt.datetime.now(dt.timezone.utc)
        cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(key.public_key())
                .serial_number(x509.random_serial_number()).not_valid_before(now-dt.timedelta(minutes=1))
                .not_valid_after(now+dt.timedelta(hours=1)).sign(key, hashes.SHA256()))
        signer = crypt.RSASigner.from_string(key.private_bytes(
            serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()),
            key_id="test")
        claims = dict(aud="web", sub="fixture", iss="https://accounts.google.com",
                      iat=int(time.time()), exp=int(time.time())+120)
        with patch("google.oauth2.id_token._fetch_certs",
                   return_value={"test": cert.public_bytes(serialization.Encoding.PEM).decode()}):
            valid = jwt.encode(signer, claims).decode()
            self.assertEqual(verify_google(valid, "web")["sub"], "fixture")
            alternate = jwt.encode(signer, dict(claims, sub="different")).decode()
            bad = valid.rsplit(".", 1)[0]+"."+alternate.rsplit(".", 1)[1]
            self.assertRaises(PermissionError, verify_google, bad, "web")
            self.assertRaises(PermissionError, verify_google, valid, "other")
