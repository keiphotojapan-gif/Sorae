"""Exercise the actual Android SDK verifier using disposable signed APKs."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
import hashlib
from prepare_sorae_release import build_tools, verify_apk_signer, require_signer

def command(*args):
    return subprocess.check_output([str(a) for a in args], stderr=subprocess.STDOUT)

class ApkSignatureTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory(prefix="sorae-apk-test-")
        cls.addClassCleanup(cls.temp.cleanup)
        cls.root = Path(cls.temp.name)
        cls.tools = build_tools()
        sdk = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"])
        platforms = [p / "android.jar" for p in (sdk / "platforms").glob("android-*")
                     if (p / "android.jar").is_file()]
        if not platforms:
            raise RuntimeError("Android platform android.jar required")
        manifest = cls.root / "AndroidManifest.xml"
        manifest.write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android" '
                            'package="com.sorae.fixture" android:versionCode="1" android:versionName="1.0">'
                            '<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>'
                            '<application android:hasCode="false"/></manifest>')
        cls.unsigned = cls.root / "unsigned.apk"
        command(cls.tools / "aapt", "package", "-f", "-M", manifest,
                "-I", sorted(platforms)[-1], "-F", cls.unsigned)
        cls.key = cls.root / "fixture.jks"
        password = "disposable-test-key"
        command("keytool", "-genkeypair", "-keystore", cls.key,
                "-storetype", "JKS", "-alias", "fixture", "-keyalg", "RSA", "-keysize", "2048",
                "-dname", "CN=Sorae APK verification test", "-validity", "2",
                "-storepass", password, "-keypass", password, "-noprompt")
        cert = subprocess.check_output(["keytool", "-exportcert", "-keystore", str(cls.key),
                                       "-alias", "fixture", "-storepass", password],
                                      stderr=subprocess.PIPE)
        cls.expected = hashlib.sha256(cert).hexdigest()
        cls.signed = cls.root / "signed.apk"
        command(cls.tools / "apksigner", "sign", "--ks", cls.key,
                "--ks-key-alias", "fixture", "--ks-pass", "pass:" + password,
                "--key-pass", "pass:" + password, "--out", cls.signed, cls.unsigned)

    def test_actual_signed_apk_matches_keystore(self):
        fingerprint = verify_apk_signer(self.tools, self.signed)
        self.assertEqual(fingerprint, self.expected)
        require_signer(fingerprint, self.expected, self.signed.name)

    def test_unsigned_apk_is_rejected(self):
        with self.assertRaises(ValueError):
            verify_apk_signer(self.tools, self.unsigned)

    def test_wrong_certificate_is_rejected(self):
        fingerprint = verify_apk_signer(self.tools, self.signed)
        with self.assertRaisesRegex(ValueError, "does not match"):
            require_signer(fingerprint, "0" * 64, self.signed.name)

if __name__ == "__main__":
    unittest.main()
