#!/usr/bin/env bash
# Builds this app as it was at a given commit, the "before" of a measurement,
# and copies its release APK, bundle and instrumented test APK (fixture
# provider) into DIR as before.apk, before.aab and before-fixtures.apk.
#
#   scripts/build-before.sh DIR [COMMIT]
#
# COMMIT defaults to the last commit before the phone design round.
set -euo pipefail

DIR=$(realpath "${1:?usage: scripts/build-before.sh DIR [COMMIT]}")
COMMIT=${2:-b9d2309c3906fa2a9240fb0a31d0f7d248d6cb18}
WORK=${WORK:-$(mktemp -d)}

REF=$(git rev-parse --verify "$COMMIT^{commit}" 2>/dev/null || { git fetch --quiet --depth 1 origin "$COMMIT" && git rev-parse FETCH_HEAD; })
git worktree add --quiet --detach "$WORK/before" "$REF"
echo "Before: this app at $(git rev-parse --short "$REF")"
(cd "$WORK/before" && ./gradlew --no-daemon -q -PdebugSignRelease :app:assembleRelease :app:bundleRelease :app:assembleDebugAndroidTest)
mkdir -p "$DIR"
cp "$WORK/before/app/build/outputs/apk/release/app-release.apk" "$DIR/before.apk"
cp "$WORK/before/app/build/outputs/bundle/release/app-release.aab" "$DIR/before.aab"
cp "$WORK/before/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk" "$DIR/before-fixtures.apk"
