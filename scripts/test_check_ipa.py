import plistlib
import tempfile
import unittest
import zipfile
from pathlib import Path

from check_ipa import INFO_PLIST, check_ipa


def make_ipa(folder: Path, info: dict | None, name: str = "app.ipa") -> str:
    path = folder / name
    with zipfile.ZipFile(path, "w") as ipa:
        ipa.writestr("Payload/Circlet.app/Circlet", b"binary")
        if info is not None:
            ipa.writestr(INFO_PLIST, plistlib.dumps(info, fmt=plistlib.FMT_BINARY))
    return str(path)


GOOD = {"CFBundleIdentifier": "app.circlet", "CFBundleShortVersionString": "0.9.3", "CFBundleVersion": "53"}


class CheckIpaTest(unittest.TestCase):
    def setUp(self):
        self.folder = Path(tempfile.mkdtemp())

    def test_accepts_matching_bundle(self):
        self.assertEqual([], check_ipa(make_ipa(self.folder, GOOD), "0.9.3", "53"))

    def test_reports_wrong_build_and_bundle(self):
        info = dict(GOOD, CFBundleVersion="52", CFBundleIdentifier="other")
        problems = check_ipa(make_ipa(self.folder, info), "0.9.3", "53")
        self.assertEqual(2, len(problems))

    def test_reports_missing_info_plist(self):
        self.assertIn("missing", check_ipa(make_ipa(self.folder, None), "0.9.3", "53")[0])

    def test_reports_truncated_file(self):
        path = make_ipa(self.folder, GOOD)
        data = Path(path).read_bytes()
        Path(path).write_bytes(data[: len(data) // 2])
        self.assertIn("not a valid zip", check_ipa(path, "0.9.3", "53")[0])


if __name__ == "__main__":
    unittest.main()
