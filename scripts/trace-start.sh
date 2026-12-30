#!/usr/bin/env bash
# Finds what a slow start waits for: starts one release build again and again
# with the small file, records a system trace of each start, and prints where
# the time of the slowest and the fastest start went (scripts/read-trace.py).
#
#   scripts/trace-start.sh DIR LABEL [STARTS]
#
# DIR holds LABEL.apk and LABEL-fixtures.apk, as for scripts/measure.sh.
set -euo pipefail

DIR=${1:?usage: scripts/trace-start.sh DIR LABEL [STARTS]}
LABEL=${2:?usage: scripts/trace-start.sh DIR LABEL [STARTS]}
STARTS=${3:-12}
PKG=io.github.abooodbah.leanslides
FILE=${FILE:-desktop/tests/hosts/fixtures/smoke.pptx}
TYPE=application/vnd.openxmlformats-officedocument.presentationml.presentation
here=$(cd "$(dirname "$0")" && pwd)
out="$DIR/traces-$LABEL"
mkdir -p "$out"

adb root >/dev/null && adb wait-for-device
adb install -r -d "$DIR/$LABEL-fixtures.apk" >/dev/null
adb install -r -d "$DIR/$LABEL.apk" >/dev/null

start() {
  adb shell am force-stop "$PKG"
  adb logcat -c
  adb shell am start-activity -W -n "$PKG/.MainActivity" -a android.intent.action.VIEW \
    -d "content://$PKG.fixtures/$FILE" -t "$TYPE" --grant-read-uri-permission >/dev/null
}

start # warm-up: the first start compiles and caches
sleep 5
for number in $(seq 1 "$STARTS"); do
  adb shell atrace --async_start -b 65536 -a "$PKG" gfx view webview wm am sched dalvik >/dev/null
  start
  sleep 7
  adb shell atrace --async_stop -z > "$out/$number.trace" 2>/dev/null || true
  adb logcat -d -s LeanSlidesTiming:I | tr -d '\r' > "$out/$number.log"
  adb shell dumpsys gfxinfo "$PKG" framestats | tr -d '\r' > "$out/$number.frames"
done
adb shell am force-stop "$PKG"
python3 -I "$here/read-trace.py" "$out"
