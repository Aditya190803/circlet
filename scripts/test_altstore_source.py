"""Unit tests for scripts/altstore_source.py."""

from __future__ import annotations

import json
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import altstore_source  # noqa: E402


class AltStoreSourceTest(unittest.TestCase):
    def test_build_source_v2_shape(self) -> None:
        download_url = (
            "https://github.com/Aditya190803/circlet/releases/download/"
            "v0.9.2/Circlet-0.9.2.ipa"
        )
        source = altstore_source.build_source(
            version="0.9.2",
            build_version="52",
            date="2026-12-08T10:00:00Z",
            download_url=download_url,
            size=14_235_648,
            release_notes="Initial iPhone placeholder build.",
        )

        self.assertEqual(source["name"], "Circlet")
        self.assertEqual(source["identifier"], "app.circlet.source")
        self.assertTrue(source["subtitle"])
        self.assertTrue(source["iconURL"].startswith("https://raw.githubusercontent.com/"))
        self.assertTrue(source["iconURL"].endswith(".png"))
        self.assertEqual(source["news"], [])

        self.assertEqual(len(source["apps"]), 1)
        app = source["apps"][0]
        self.assertEqual(app["name"], "Circlet")
        self.assertEqual(app["bundleIdentifier"], "app.circlet")
        self.assertEqual(app["developerName"], "Aditya190803")
        self.assertTrue(app["localizedDescription"])
        self.assertEqual(app["iconURL"], source["iconURL"])
        self.assertRegex(app["tintColor"], r"^#[0-9A-Fa-f]{6}$")

        privacy = app["appPermissions"]["privacy"]
        self.assertIn("NSBluetoothAlwaysUsageDescription", privacy)
        self.assertTrue(privacy["NSBluetoothAlwaysUsageDescription"])
        self.assertIsInstance(app["appPermissions"]["entitlements"], list)

        self.assertEqual(len(app["versions"]), 1)
        ver = app["versions"][0]
        self.assertEqual(
            ver,
            {
                "version": "0.9.2",
                "buildVersion": "52",
                "date": "2026-12-08T10:00:00Z",
                "localizedDescription": "Initial iPhone placeholder build.",
                "downloadURL": download_url,
                "size": 14_235_648,
                "minOSVersion": "16.0",
            },
        )

    def test_empty_release_notes_falls_back_to_version_label(self) -> None:
        source = altstore_source.build_source(
            version="0.9.3",
            build_version="53",
            date="2026-12-09T00:00:00Z",
            download_url="https://example.com/Circlet-0.9.3.ipa",
            size=1024,
            release_notes="   \n",
        )
        self.assertEqual(
            source["apps"][0]["versions"][0]["localizedDescription"],
            "Circlet 0.9.3",
        )

    def test_cli_reads_ipa_size_and_notes_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_dir = Path(tmp)
            ipa_path = tmp_dir / "Circlet-0.9.2.ipa"
            ipa_path.write_bytes(b"PK\x03\x04" + b"\x00" * 1020)
            notes_path = tmp_dir / "notes.md"
            notes_path.write_text("Line 1\nLine 2\n", encoding="utf-8")
            out_path = tmp_dir / "altstore-source.json"

            rc = altstore_source.main(
                [
                    "--version",
                    "0.9.2",
                    "--build-version",
                    "52",
                    "--date",
                    "2026-12-08T10:00:00Z",
                    "--download-url",
                    "https://github.com/Aditya190803/circlet/releases/download/v0.9.2/Circlet-0.9.2.ipa",
                    "--ipa",
                    str(ipa_path),
                    "--release-notes-file",
                    str(notes_path),
                    "--output",
                    str(out_path),
                ]
            )
            self.assertEqual(rc, 0)
            data = json.loads(out_path.read_text(encoding="utf-8"))
            version_entry = data["apps"][0]["versions"][0]
            self.assertEqual(version_entry["size"], 1024)
            self.assertEqual(version_entry["localizedDescription"], "Line 1\nLine 2")

    def test_rejects_negative_size(self) -> None:
        with self.assertRaises(ValueError):
            altstore_source.build_source(
                version="0.9.2",
                build_version="52",
                date="2026-12-08",
                download_url="https://example.com/app.ipa",
                size=-1,
            )


if __name__ == "__main__":
    unittest.main()
