#!/usr/bin/env bash
# Builds this app as it was at a given commit, the "before" of a measurement,
# and copies its release APK, bundle and instrumented test APK (fixture
# provider) into DIR as LABEL.apk, LABEL.aab and LABEL-fixtures.apk.
#
#   scripts/build-before.sh DIR [COMMIT [LABEL]]
#
# COMMIT defaults to version 0.2.0 and LABEL to "before".
set -euo pipefail

DIR=$(realpath "${1:?usage: scripts/build-before.sh DIR [COMMIT [LABEL]]}")
COMMIT=${2:-f56d33c2cdcb46c6ed1822b885fa4e3f09fe2545}
LABEL=${3:-before}
WORK=${WORK:-$(mktemp -d)}

REF=$(git rev-parse --verify "$COMMIT^{commit}" 2>/dev/null || { git fetch --quiet --depth 1 origin "$COMMIT" && git rev-parse FETCH_HEAD; })
git worktree add --quiet --detach "$WORK/$LABEL" "$REF"
echo "$LABEL: this app at $(git rev-parse --short "$REF")"
(cd "$WORK/$LABEL" && ./gradlew --no-daemon -q -PdebugSignRelease :app:assembleRelease :app:bundleRelease :app:assembleDebugAndroidTest)
mkdir -p "$DIR"
cp "$WORK/$LABEL/app/build/outputs/apk/release/app-release.apk" "$DIR/$LABEL.apk"
cp "$WORK/$LABEL/app/build/outputs/bundle/release/app-release.aab" "$DIR/$LABEL.aab"
cp "$WORK/$LABEL/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk" "$DIR/$LABEL-fixtures.apk"
