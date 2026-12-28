import unittest
from prepare_sorae_release import verify_progress, version_tuple, source_version

class ReleaseTests(unittest.TestCase):
    def test_numeric_versions(self):
        self.assertGreater(version_tuple("1.12.1"), version_tuple("1.12"))
        self.assertGreater(version_tuple("1.10"), version_tuple("1.9"))
        with self.assertRaises(ValueError):
            version_tuple("1.12-beta2")

    def test_version_and_signer(self):
        previous = {"version":"1.12", "versionCode":48, "certificateSha256":"a"*64}
        current = {"version":"1.12.1", "versionCode":49, "certificateSha256":"a"*64}
        verify_progress(previous, current)
        for wrong in (dict(current, versionCode=48), dict(current, version="1.12"),
                      dict(current, certificateSha256="b"*64)):
            with self.assertRaises(ValueError):
                verify_progress(previous, wrong)

    def test_source_version(self):
        name, code = source_version()
        self.assertTrue(name)
        self.assertGreater(code, 0)
