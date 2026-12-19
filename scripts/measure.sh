#!/usr/bin/env bash
# Measures release builds on a running emulator and prints a Markdown table.
#
#   scripts/measure.sh DIR
#
# DIR holds, from CI's measure job:
#   slides.apk, slides.aab            this branch's release build
#   slides-fixtures.apk               its instrumented test APK (fixture provider)
#   comparison.apk, comparison.aab    LeanDoc Android 0.4.0's release build
#   comparison-fixtures.apk           its instrumented test APK
#
# The two apps take turns, and their order flips every round, so drift in
# the emulator affects both alike and neither is always timed first. Every
# number comes from am start -W, the "Fully drawn" line each app logs through
# reportFullyDrawn() when its first slide or page is on screen, dumpsys
# meminfo and dumpsys gfxinfo. These are emulator numbers (x86_64, no GPU),
# not phone numbers.
set -euo pipefail

DIR=${1:?usage: scripts/measure.sh DIR}
ROUNDS=${ROUNDS:-6}          # even, so each app is timed first in half of them
STARTS_PER_ROUND=${STARTS_PER_ROUND:-3}
LARGE_ROUNDS=${LARGE_ROUNDS:-4}

LABELS=(slides comparison)
declare -A PKG=(
  [slides]=io.github.abooodbah.leanslides
  [comparison]=io.github.abooodbah.leandoc
)
declare -A NAME=([slides]="LeanSlides (this branch)" [comparison]="LeanDoc Android 0.4.0")
declare -A SMALL=(
  [slides]=desktop/tests/hosts/fixtures/smoke.pptx
  [comparison]=features/styles.docx
)
declare -A LARGE=(
  [slides]=android/features/long-300-slides.pptx
  [comparison]=features/long-300-pages.docx
)
declare -A TYPE=(
  [slides]=application/vnd.openxmlformats-officedocument.presentationml.presentation
  [comparison]=application/vnd.openxmlformats-officedocument.wordprocessingml.document
)
# A reader's gesture: sideways swipes to turn slides, upward swipes to scroll pages.
declare -A SWIPE=([slides]="900 760 180 760 200" [comparison]="540 1800 540 600 250")

log() { echo "[measure] $*" >&2; }

order() {
  if (( $1 % 2 )); then printf '%s\n' "${LABELS[@]}"; else printf '%s\n' "${LABELS[@]}" | tac; fi
}

for label in "${LABELS[@]}"; do
  adb install -r -d "$DIR/$label-fixtures.apk" >/dev/null
  adb install -r -d "$DIR/$label.apk" >/dev/null
done

open_file() { # label path
  local pkg=${PKG[$1]}
  adb shell am force-stop "$pkg"
  adb logcat -c
  adb shell am start-activity -W -n "$pkg/.MainActivity" -a android.intent.action.VIEW \
    -d "content://$pkg.fixtures/$2" -t "${TYPE[$1]}" --grant-read-uri-permission | tr -d '\r'
}

to_ms() {
  sed -E 's/^\+//; s/^([0-9]+)s([0-9]+)ms$/\1 \2/; s/^([0-9]+)ms$/0 \1/' <<<"$1" |
    awk '{ print $1 * 1000 + $2 }'
}

fully_drawn() { # label seconds
  local line
  for _ in $(seq 1 $(($2 * 10))); do
    line=$(adb logcat -d | grep -o "Fully drawn ${PKG[$1]}/\.MainActivity: +[0-9a-z]*" | head -n 1 || true)
    if [ -n "$line" ]; then to_ms "${line##*: }"; return; fi
    sleep 0.1
  done
  echo NA
}

median() {
  local values
  values=$(grep -E '^[0-9]+$' | sort -n || true)
  if [ -z "$values" ]; then echo NA; return; fi
  awk '{ v[NR] = $1 } END { if (NR % 2) print v[(NR + 1) / 2]; else print int((v[NR / 2] + v[NR / 2 + 1]) / 2) }' <<<"$values"
}

range() {
  local values
  values=$(grep -E '^[0-9]+$' | sort -n || true)
  if [ -z "$values" ]; then echo NA; return; fi
  echo "$(head -n 1 <<<"$values") to $(tail -n 1 <<<"$values")"
}

count() { grep -cE '^[0-9]+$' || true; }

pss_of() {
  adb shell dumpsys meminfo "$1" | tr -d '\r' |
    awk '/TOTAL PSS:/ { print $3; exit } /^ *TOTAL +[0-9]/ { print $2; exit }'
}

# WebView renderers are isolated processes, listed in the system-wide table.
renderer_pss() {
  adb shell dumpsys meminfo | tr -d '\r' | awk '
    /Total PSS by process:/ { inside = 1; next }
    inside && /^ *$/ { inside = 0 }
    inside && /sandboxed_process/ { value = $1; gsub(/[,K:]/, "", value); total += value }
    END { print total + 0 }'
}

# Cold start with the small file.
declare -A FIRST=() DRAWN=()
for round in $(seq 1 "$ROUNDS"); do
  mapfile -t ordered < <(order "$round")
  for position in "${!ordered[@]}"; do
    label=${ordered[$position]}
    open_file "$label" "${SMALL[$label]}" >/dev/null # warm-up: the first start compiles and caches
    fully_drawn "$label" 30 >/dev/null
    for _ in $(seq 1 "$STARTS_PER_ROUND"); do
      total=$(open_file "$label" "${SMALL[$label]}" | sed -n 's/^TotalTime: *//p')
      drawn=$(fully_drawn "$label" 30)
      log "round $round $label (timed $((position + 1)) of 2): first frame ${total:-NA} ms, drawn $drawn ms"
      FIRST[$label]+="${total:-NA}"$'\n'
      DRAWN[$label]+="$drawn"$'\n'
    done
    adb shell am force-stop "${PKG[$label]}"
  done
done

# The large file: time to the first slide or page, then memory once it is shown.
declare -A LARGE_DRAWN=() APP=() RENDERER=() TOTAL=()
for round in $(seq 1 "$LARGE_ROUNDS"); do
  mapfile -t ordered < <(order "$round")
  for label in "${ordered[@]}"; do
    open_file "$label" "${LARGE[$label]}" >/dev/null
    drawn=$(fully_drawn "$label" 120)
    sleep 8
    app=$(pss_of "${PKG[$label]}")
    renderer=$(renderer_pss)
    total=NA
    if [[ "$app" =~ ^[0-9]+$ ]]; then total=$((app + renderer)); fi
    log "large round $round $label: drawn $drawn ms, app ${app:-NA} KB, renderer $renderer KB"
    LARGE_DRAWN[$label]+="$drawn"$'\n'
    APP[$label]+="${app:-NA}"$'\n'
    RENDERER[$label]+="$renderer"$'\n'
    TOTAL[$label]+="$total"$'\n'
    adb shell am force-stop "${PKG[$label]}"
  done
done

# Frames while a reader moves through the large file: twenty swipes.
declare -A FRAMES=() JANK=() P90=()
for label in "${LABELS[@]}"; do
  open_file "$label" "${LARGE[$label]}" >/dev/null
  fully_drawn "$label" 120 >/dev/null
  sleep 5
  focus=$(adb shell dumpsys window | tr -d '\r' | grep -m 1 'mCurrentFocus=' || true)
  if ! grep -q "${PKG[$label]}" <<<"$focus"; then
    log "$label: swipes not measured, another window has focus: $focus"
    FRAMES[$label]="not measured"; JANK[$label]="not measured"; P90[$label]=NA
    continue
  fi
  adb shell dumpsys gfxinfo "${PKG[$label]}" reset >/dev/null
  for _ in $(seq 1 20); do
    # shellcheck disable=SC2086
    adb shell input swipe ${SWIPE[$label]}
    sleep 0.6
  done
  gfx=$(adb shell dumpsys gfxinfo "${PKG[$label]}" | tr -d '\r')
  FRAMES[$label]=$(sed -n 's/^Total frames rendered: *//p' <<<"$gfx" | head -n 1)
  JANK[$label]=$(sed -n 's/^Janky frames: *//p' <<<"$gfx" | head -n 1)
  P90[$label]=$(sed -n 's/^90th percentile: *//p' <<<"$gfx" | head -n 1)
  log "$label swipes: frames ${FRAMES[$label]:-NA}, janky ${JANK[$label]:-NA}, p90 ${P90[$label]:-NA}"
  if [ "$label" = slides ]; then
    counter=$(adb logcat -d -s LeanSlidesTiming:I | grep -c "rendered slide" || true)
    log "slides drawn during the swipes (rendered lines): $counter"
  fi
  adb shell am force-stop "${PKG[$label]}"
done

# What Google Play delivers per ABI: bundletool's split APKs for one device.
BUNDLETOOL=${BUNDLETOOL:-bundletool.jar}
declare -A ABI_SIZE=()
for label in "${LABELS[@]}"; do
  for abi in arm64-v8a armeabi-v7a x86_64; do
    spec=$(mktemp --suffix=.json)
    out=$(mktemp -d)
    echo "{\"supportedAbis\":[\"$abi\"],\"supportedLocales\":[\"en-US\"],\"screenDensity\":420,\"sdkVersion\":34}" > "$spec"
    if java -jar "$BUNDLETOOL" build-apks --bundle="$DIR/$label.aab" --output="$out/a.apks" --device-spec="$spec" >/dev/null 2>&1 &&
      java -jar "$BUNDLETOOL" extract-apks --apks="$out/a.apks" --device-spec="$spec" --output-dir="$out/x" >/dev/null 2>&1; then
      ABI_SIZE["$label|$abi"]=$(cat "$out"/x/*.apk | wc -c)
    else
      ABI_SIZE["$label|$abi"]=NA
    fi
    rm -rf "$spec" "$out"
  done
done

webview=$(adb shell dumpsys webviewupdate | tr -d '\r' | grep -m 1 -i "current webview package" || true)
echo "### Measurements on the emulator"
echo
echo "Emulator: API $(adb shell getprop ro.build.version.sdk | tr -d '\r'), $(adb shell getprop ro.product.cpu.abi | tr -d '\r'), WebView $(sed -E 's/.*\(([^)]*)\)[^(]*$/\1/' <<<"$webview")."
echo "Release builds, signed with the debug key. Medians, with the range in brackets."
echo "Cold starts: $ROUNDS rounds of $STARTS_PER_ROUND per app after one warm-up start; order flips every round."
echo
echo "| | ${NAME[slides]} | ${NAME[comparison]} |"
echo "| --- | ---: | ---: |"
row() { # title, then one value per label
  local title=$1; shift
  echo "| $title | $1 | $2 |"
}
cell() { # values
  local values=$1
  echo "$(median <<<"$values") ($(range <<<"$values"), n=$(count <<<"$values"))"
}
row "Small file" "smoke.pptx" "styles.docx"
row "Cold start to first frame, ms" "$(cell "${FIRST[slides]}")" "$(cell "${FIRST[comparison]}")"
row "Cold start to first slide or page drawn, ms" "$(cell "${DRAWN[slides]}")" "$(cell "${DRAWN[comparison]}")"
row "Large file" "long-300-slides.pptx" "long-300-pages.docx"
row "Cold start to first slide or page drawn, ms" "$(cell "${LARGE_DRAWN[slides]}")" "$(cell "${LARGE_DRAWN[comparison]}")"
row "App process PSS after opening, KB" "$(cell "${APP[slides]}")" "$(cell "${APP[comparison]}")"
row "WebView renderer PSS, KB" "$(cell "${RENDERER[slides]}")" "$(cell "${RENDERER[comparison]}")"
row "Total PSS, KB" "$(cell "${TOTAL[slides]}")" "$(cell "${TOTAL[comparison]}")"
row "Frames during 20 swipes" "${FRAMES[slides]:-NA}" "${FRAMES[comparison]:-NA}"
row "Janky frames" "${JANK[slides]:-NA}" "${JANK[comparison]:-NA}"
row "90th percentile frame time" "${P90[slides]:-NA}" "${P90[comparison]:-NA}"
for abi in arm64-v8a armeabi-v7a x86_64; do
  row "Download from Google Play, $abi, bytes" "${ABI_SIZE[slides|$abi]}" "${ABI_SIZE[comparison|$abi]}"
done
echo
echo "Download size: bundletool split APKs for one device (API 34, 420 dpi, en-US), summed."
