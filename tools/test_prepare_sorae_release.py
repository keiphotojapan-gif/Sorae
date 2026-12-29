import unittest
from unittest.mock import patch
from pathlib import Path
from prepare_sorae_release import verify_progress, version_tuple, source_version, next_generation_version

class ReleaseTests(unittest.TestCase):
    def test_numeric_versions(self):
        self.assertGreater(version_tuple("1.12.1"), version_tuple("1.12"))
        self.assertGreater(version_tuple("1.10"), version_tuple("1.9"))
        with self.assertRaises(ValueError):
            version_tuple("1.12-beta2")

    def test_generation_versions(self):
        self.assertGreater(version_tuple("0A-000"), version_tuple("1.13.2"))
        self.assertGreater(version_tuple("1B-000"), version_tuple("9A-999"))
        self.assertEqual(next_generation_version("0A-000", "patch"), "0A-001")
        self.assertEqual(next_generation_version("0A-019", "minor"), "0A-020")
        self.assertEqual(next_generation_version("0A-199", "major"), "0A-200")
        self.assertEqual(next_generation_version("0A-009", "patch"), "1A-000")
        self.assertEqual(next_generation_version("9A-900", "major"), "1B-000")
        self.assertEqual(next_generation_version("2A-999", "generation"), "3A-000")
        with self.assertRaises(ValueError):
            next_generation_version("9Z-999", "patch")
        for invalid in ("0a-000", "0A-1000", "0A-000-beta2", "10A-000"):
            with self.assertRaises(ValueError):
                version_tuple(invalid)

    def test_version_and_signer(self):
        previous = {"version":"1.12", "versionCode":48, "certificateSha256":"a"*64}
        current = {"version":"1.12.1", "versionCode":49, "certificateSha256":"a"*64}
        verify_progress(previous, current)
        for wrong in (dict(current, versionCode=48), dict(current, version="1.12"),
                      dict(current, certificateSha256="b"*64)):
            with self.assertRaises(ValueError):
                verify_progress(previous, wrong)

    def test_source_version(self):
        name, code = source_version(allow_beta=True)
        version_tuple(name.split('-beta', 1)[0])
        self.assertGreater(code, 0)

    def test_beta_is_buildable_but_not_publishable(self):
        source = ('extra["soraeVersionName"] = "0A-200"\n'
                  'extra["soraeVersionCode"] = 58\n'
                  'extra["soraeBetaSuffix"] = "beta1"\n')
        with patch.object(Path, "read_text", return_value=source):
            self.assertEqual(source_version(allow_beta=True), ("0A-200-beta1", 58))
            with self.assertRaises(ValueError):
                source_version()
        with patch.object(Path, "read_text", return_value=source.replace('"beta1"', '""')):
            self.assertEqual(source_version(), ("0A-200", 58))
