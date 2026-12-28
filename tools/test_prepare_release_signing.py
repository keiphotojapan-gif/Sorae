import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path
from prepare_release_signing import check_key, store_type, property_value

@unittest.skipUnless(all(shutil.which(x) for x in ("keytool", "javac", "java")), "JDK required")
class SigningTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory(prefix="sorae-signing-test-")
        cls.addClassCleanup(cls.temp.cleanup)
        cls.valid = {"KEYSTORE_PASSWORD": "fixture-store-password",
                     "KEY_ALIAS": "sorae", "KEY_PASSWORD": "fixture-key-password"}
        cls.keys = {}
        for kind in ("JKS", "PKCS12"):
            p = Path(cls.temp.name) / (kind + ".jks")
            values = dict(cls.valid)
            if kind == "PKCS12":
                values["KEY_PASSWORD"] = values["KEYSTORE_PASSWORD"]
            subprocess.run(["keytool", "-genkeypair", "-alias", "sorae",
                            "-dname", "CN=Signing test", "-keyalg", "RSA", "-keysize", "2048",
                            "-validity", "2", "-storetype", kind, "-keystore", str(p),
                            "-storepass", values["KEYSTORE_PASSWORD"], "-keypass", values["KEY_PASSWORD"],
                            "-noprompt"], check=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
            cls.keys[kind] = (p.read_bytes(), values)

    def test_valid_jks_and_pkcs12(self):
        for kind, (data, values) in self.keys.items():
            self.assertEqual(check_key(data, values), kind)

    def test_wrong_store_password(self):
        data, values = self.keys["JKS"]
        with self.assertRaisesRegex(ValueError, "KEYSTORE_PASSWORD|KEYSTORE_BASE64"):
            check_key(data, dict(values, KEYSTORE_PASSWORD="fixture-wrong-password"))

    def test_wrong_alias(self):
        data, values = self.keys["JKS"]
        with self.assertRaisesRegex(ValueError, "KEY_ALIAS"):
            check_key(data, dict(values, KEY_ALIAS="missing"))

    def test_wrong_key_password(self):
        data, values = self.keys["JKS"]
        with self.assertRaisesRegex(ValueError, "KEY_PASSWORD"):
            check_key(data, dict(values, KEY_PASSWORD="fixture-wrong-password"))

    def test_wrong_format(self):
        with self.assertRaisesRegex(ValueError, "KEYSTORE_BASE64"):
            store_type(b"not a keystore")
        with self.assertRaisesRegex(ValueError, "KEYSTORE_BASE64"):
            store_type(bytes.fromhex("feedfeed"))

    def test_properties_escape(self):
        self.assertEqual(property_value(" a:b\\c"), r"\ a\:b\\c")

    def test_verified_certificate_fingerprint(self):
        data, values = self.keys["JKS"]
        kind, fingerprint = check_key(data, values, include_fingerprint=True)
        self.assertEqual(kind, "JKS")
        der = subprocess.check_output(["keytool", "-exportcert",
            "-keystore", str(Path(self.temp.name) / "JKS.jks"),
            "-alias", values["KEY_ALIAS"], "-storepass", values["KEYSTORE_PASSWORD"]])
        import hashlib
        self.assertEqual(fingerprint, hashlib.sha256(der).hexdigest())
