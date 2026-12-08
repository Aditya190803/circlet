#!/usr/bin/env python3
"""Check that an IPA is an intact Circlet app bundle with the expected version and build number."""

from __future__ import annotations

import plistlib
import sys
import zipfile

BUNDLE_IDENTIFIER = "app.circlet"
INFO_PLIST = "Payload/Circlet.app/Info.plist"


def check_ipa(path: str, version: str, build: str) -> list[str]:
    """Returns the problems found; an empty list means the IPA is fine."""
    try:
        with zipfile.ZipFile(path) as ipa:
            broken = ipa.testzip()
            if broken is not None:
                return [f"{broken} is corrupt"]
            try:
                info = plistlib.loads(ipa.read(INFO_PLIST))
            except KeyError:
                return [f"{INFO_PLIST} is missing"]
    except zipfile.BadZipFile as error:
        return [f"not a valid zip: {error}"]
    expected = {
        "CFBundleIdentifier": BUNDLE_IDENTIFIER,
        "CFBundleShortVersionString": version,
        "CFBundleVersion": build,
    }
    return [
        f"{key} is {info.get(key)!r}, expected {value!r}"
        for key, value in expected.items()
        if info.get(key) != value
    ]


def main(argv: list[str]) -> int:
    if len(argv) != 4:
        print("usage: check_ipa.py IPA VERSION BUILD", file=sys.stderr)
        return 2
    problems = check_ipa(argv[1], argv[2], argv[3])
    for problem in problems:
        print(f"{argv[1]}: {problem}", file=sys.stderr)
    return 1 if problems else 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
