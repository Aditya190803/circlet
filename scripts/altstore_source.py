#!/usr/bin/env python3
"""Generate an AltStore v2 source JSON file for a Circlet iOS release."""

from __future__ import annotations

import argparse
import datetime as dt
import json
from pathlib import Path
import sys
from typing import Any

REPO = "Aditya190803/circlet"
SOURCE_NAME = "Circlet"
SOURCE_IDENTIFIER = "app.circlet.source"
SOURCE_SUBTITLE = "Preview of Circlet for iPhone, for WHOOP 4.0 and 5.0 straps."
APP_NAME = "Circlet"
BUNDLE_IDENTIFIER = "app.circlet"
DEVELOPER_NAME = "Aditya190803"
APP_SUBTITLE = "Sleep, recovery and strain on your phone"
APP_DESCRIPTION = (
    "Preview: Circlet for iPhone reads your WHOOP 4.0 or 5.0 / MG strap over Bluetooth and "
    "works out sleep, recovery and strain on the phone, with no account or subscription. "
    "It is new and not yet tested on many devices. Cloud backup, WHOOP history import and "
    "route recording are Android-only for now. Not affiliated with WHOOP, Inc."
)
ICON_URL = (
    f"https://raw.githubusercontent.com/{REPO}/master/"
    "iosApp/Circlet/Assets.xcassets/AppIcon.appiconset/AppIcon.png"
)
WEBSITE_URL = f"https://github.com/{REPO}"
TINT_COLOR = "#16EC06"
MIN_OS_VERSION = "16.0"
BLUETOOTH_USAGE_DESCRIPTION = (
    "Circlet connects to your WHOOP strap to read your heart rate, sleep and activity."
)


def build_source(
    *,
    version: str,
    build_version: str,
    date: str,
    download_url: str,
    size: int,
    release_notes: str = "",
    min_os_version: str = MIN_OS_VERSION,
    icon_url: str = ICON_URL,
) -> dict[str, Any]:
    if not version.strip():
        raise ValueError("version must not be empty")
    if not str(build_version).strip():
        raise ValueError("build_version must not be empty")
    if not date.strip():
        raise ValueError("date must not be empty")
    if not download_url.strip():
        raise ValueError("download_url must not be empty")
    if size < 0:
        raise ValueError("size must be non-negative")

    notes = release_notes.strip() or f"Circlet {version}"
    return {
        "name": SOURCE_NAME,
        "identifier": SOURCE_IDENTIFIER,
        "subtitle": SOURCE_SUBTITLE,
        "iconURL": icon_url,
        "website": WEBSITE_URL,
        "tintColor": TINT_COLOR,
        "apps": [
            {
                "name": APP_NAME,
                "bundleIdentifier": BUNDLE_IDENTIFIER,
                "developerName": DEVELOPER_NAME,
                "subtitle": APP_SUBTITLE,
                "localizedDescription": APP_DESCRIPTION,
                "iconURL": icon_url,
                "tintColor": TINT_COLOR,
                "versions": [
                    {
                        "version": version.strip(),
                        "buildVersion": str(build_version).strip(),
                        "date": date.strip(),
                        "localizedDescription": notes,
                        "downloadURL": download_url.strip(),
                        "size": int(size),
                        "minOSVersion": min_os_version.strip(),
                    }
                ],
                "appPermissions": {
                    "entitlements": [],
                    "privacy": {
                        "NSBluetoothAlwaysUsageDescription": BLUETOOTH_USAGE_DESCRIPTION,
                    },
                },
            }
        ],
        "news": [],
    }


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Generate AltStore v2 source JSON for a Circlet release.",
    )
    parser.add_argument("--version", required=True, help="Marketing version (e.g. 0.9.2)")
    parser.add_argument("--build-version", required=True, help="Numeric build version (e.g. 52)")
    parser.add_argument(
        "--date",
        default=dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        help="ISO-8601 release date or timestamp (defaults to current UTC time)",
    )
    parser.add_argument("--download-url", required=True, help="Release asset URL of the IPA")
    size_group = parser.add_mutually_exclusive_group(required=True)
    size_group.add_argument("--size", type=int, help="IPA file size in bytes")
    size_group.add_argument("--ipa", type=Path, help="Path to the IPA file to measure size from")
    notes_group = parser.add_mutually_exclusive_group()
    notes_group.add_argument("--release-notes", default="", help="Release notes body text")
    notes_group.add_argument(
        "--release-notes-file",
        type=Path,
        help="Path to a text file containing release notes",
    )
    parser.add_argument("--min-os-version", default=MIN_OS_VERSION, help="Minimum iOS version")
    parser.add_argument("--icon-url", default=ICON_URL, help="Public URL to the app icon PNG")
    parser.add_argument(
        "--output",
        default="-",
        help="Output JSON file path, or '-' for stdout (default: '-')",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    size = args.size if args.size is not None else args.ipa.stat().st_size
    if args.release_notes_file is not None:
        release_notes = args.release_notes_file.read_text(encoding="utf-8")
    else:
        release_notes = args.release_notes

    source = build_source(
        version=args.version,
        build_version=args.build_version,
        date=args.date,
        download_url=args.download_url,
        size=size,
        release_notes=release_notes,
        min_os_version=args.min_os_version,
        icon_url=args.icon_url,
    )
    rendered = json.dumps(source, indent=2) + "\n"
    if args.output == "-":
        sys.stdout.write(rendered)
    else:
        out_path = Path(args.output)
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(rendered, encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
