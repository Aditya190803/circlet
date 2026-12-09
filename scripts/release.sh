#!/usr/bin/env bash
# Publishes the version in app/build.gradle.kts as a GitHub release that installed apps update from.
# Usage: scripts/release.sh NOTES.md
# The APK is built here, not in CI, because updates must be signed with this machine's key.
set -euo pipefail
cd "$(dirname "$0")/.."

notes=${1:?usage: scripts/release.sh NOTES.md}
version=$(sed -n 's/^ *versionName = "\(.*\)"/\1/p' app/build.gradle.kts)
tag="v$version"
repo=Aditya190803/circlet
export GH_TOKEN=${GH_TOKEN:-$(gh auth token -u Aditya190803)}

if gh release view "$tag" -R "$repo" >/dev/null 2>&1; then
    echo "$tag is already published. Bump versionCode and versionName first." >&2
    exit 1
fi
if [ -n "$(git status --porcelain)" ]; then
    echo "Commit your changes first; the release is tagged at HEAD." >&2
    exit 1
fi

./gradlew.bat test :app:assembleRelease -q
apk="build/release/circlet-$version.apk"
mkdir -p build/release
cp app/build/outputs/apk/release/app-release.apk "$apk"

git tag -a "$tag" -m "Circlet $version"
git push "https://x-access-token:$GH_TOKEN@github.com/$repo.git" HEAD:master "$tag"
gh release create "$tag" "$apk" -R "$repo" --title "Circlet $version" --notes-file "$notes"
echo "Published $tag. GitHub Actions now runs iOS Build, then iOS Publish attaches the iPhone build and updates the AltStore feed."
