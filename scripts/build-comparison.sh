#!/usr/bin/env bash
# Builds LeanDoc Android 0.4.0, the app LeanSlides is measured against, from
# its public tag, and copies its release APK, bundle and instrumented test APK
# (whose fixture provider serves its test documents) into DIR as
# comparison.apk, comparison.aab and comparison-fixtures.apk.
#
#   scripts/build-comparison.sh DIR
set -euo pipefail

DIR=$(realpath "${1:?usage: scripts/build-comparison.sh DIR}")
REPO=https://github.com/abooodbah/leandoc-android.git
TAG=v0.4.0
WORK=${WORK:-$(mktemp -d)}

git clone --quiet --depth 1 --branch "$TAG" "$REPO" "$WORK/comparison"
echo "Comparison: LeanDoc Android $TAG ($(git -C "$WORK/comparison" rev-parse --short HEAD))"
(cd "$WORK/comparison" && ./gradlew --no-daemon -q -PdebugSignRelease :app:assembleRelease :app:bundleRelease :app:assembleDebugAndroidTest)
mkdir -p "$DIR"
cp "$WORK/comparison/app/build/outputs/apk/release/app-release.apk" "$DIR/comparison.apk"
cp "$WORK/comparison/app/build/outputs/bundle/release/app-release.aab" "$DIR/comparison.aab"
cp "$WORK/comparison/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk" "$DIR/comparison-fixtures.apk"
