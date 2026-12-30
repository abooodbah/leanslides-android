#!/usr/bin/env bash
# Takes the design-review screenshots on a running emulator:
#
#   scripts/design-shots.sh LABEL
#
# Writes design-shots/LABEL-light-NAME.png and LABEL-dark-NAME.png. The debug
# app and the instrumented test APK must be built first. The states come from
# DesignShots.kt, which saves each picture in the app's own folder; this
# script copies them out (the debug app allows run-as).
set -euo pipefail

LABEL=${1:?usage: scripts/design-shots.sh LABEL}
PKG=io.github.abooodbah.leanslides
RUNNER=$PKG.test/androidx.test.runner.AndroidJUnitRunner

mkdir -p design-shots
adb install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >/dev/null

adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
# A change of density restarts the status bar, so this runs again after it.
quiet_status_bar() {
  demo enter
  demo clock -e hhmm 0900
  demo battery -e level 100 -e plugged false
  demo network -e wifi hide -e mobile hide -e airplane hide
  demo notifications -e visible false
}
quiet_status_bar

for mode in light dark; do
  night=no; [ "$mode" = dark ] && night=yes
  adb shell cmd uimode night "$night" >/dev/null
  adb shell run-as "$PKG" rm -rf files/shots
  adb shell am instrument -w -e designShots "$LABEL-$mode" -e narrow no -e class "$PKG.DesignShots" "$RUNNER" | tee "design-shots/run-$mode.txt"
  # Chinese, Japanese and Russian at 320 dp: the whole 1080 px screen is 320 dp wide.
  adb shell wm density 540
  sleep 5
  quiet_status_bar
  adb shell am instrument -w -e designShots "$LABEL-$mode" -e narrow yes -e class "$PKG.DesignShots" "$RUNNER" | tee "design-shots/run-$mode-320.txt"
  adb shell wm density reset
  sleep 5
  quiet_status_bar
  for file in $(adb shell run-as "$PKG" ls files/shots | tr -d '\r'); do
    adb exec-out run-as "$PKG" cat "files/shots/$file" > "design-shots/$file"
    echo "design-shots/$file $(stat -c %s "design-shots/$file") bytes"
  done
done
adb shell cmd uimode night no >/dev/null
