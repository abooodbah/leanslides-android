#!/usr/bin/env bash
# Measures release builds on a running emulator and prints a Markdown table.
#
#   scripts/measure.sh DIR
#
# DIR holds LABEL.apk, LABEL.aab and LABEL-fixtures.apk (the instrumented test
# APK, whose fixture provider serves the test files) for each label in LABELS,
# from CI's measure job:
#   before                            this app at version 0.2.0, or the commit
#                                     the run was given (scripts/build-before.sh)
#   same                              a second copy of "before". How far the two
#                                     differ is the noise of the run.
#   slides                            this branch's release build
#   old                               this app before the phone layout of 0.2.0
#   comparison                        LeanDoc Android 0.4.0's release build
#
# The apps take turns, and each is timed in every position equally often:
# each round starts one place further on, and after a full turn the order runs
# backwards for as many rounds. ROUNDS should be a multiple of twice the
# number of labels. (Turning and reversing in the same round, as this script
# did before, never changes the order of two apps.) All but "comparison" are
# the same app, so one is installed over the other as its turn comes. Every
# number comes from am start -W, the "Fully drawn" line each app logs through
# reportFullyDrawn() when its first slide or page is on screen, dumpsys
# meminfo and dumpsys gfxinfo. These are emulator numbers (x86_64, no GPU),
# not phone numbers.
#
# "Slide on the screen" is taken from screen captures, not from the app
# (scripts/on-screen.sh). Android can call a page drawn while the emulator's
# graphics thread is still at work on that picture, so "Fully drawn" can come
# well before a person sees the slide.
#
# SCREEN_ONLY=1 takes only that one. QUICK=1 stops after the cold starts with a file and the memory.
set -euo pipefail

DIR=${1:?usage: scripts/measure.sh DIR}
read -r -a LABELS <<<"${LABELS:-before same slides}"
ROUNDS=${ROUNDS:-$((2 * ${#LABELS[@]}))}
STARTS_PER_ROUND=${STARTS_PER_ROUND:-3}
LARGE_ROUNDS=${LARGE_ROUNDS:-$ROUNDS}
SLOW_MS=${SLOW_MS:-3000}

declare -A PKG=() NAME=([before]="LeanSlides before" [same]="LeanSlides before, second copy"
  [slides]="LeanSlides (this branch)" [old]="LeanSlides before 0.2.0" [comparison]="LeanDoc Android 0.4.0") SMALL=() LARGE=() TYPE=() SWIPE=()
for label in "${LABELS[@]}"; do
  if [ "$label" = comparison ]; then
    PKG[$label]=io.github.abooodbah.leandoc
    SMALL[$label]=features/styles.docx
    LARGE[$label]=features/long-300-pages.docx
    TYPE[$label]=application/vnd.openxmlformats-officedocument.wordprocessingml.document
    SWIPE[$label]="540 1800 540 600 250" # upward, to scroll pages
  else
    PKG[$label]=io.github.abooodbah.leanslides
    SMALL[$label]=desktop/tests/hosts/fixtures/smoke.pptx
    LARGE[$label]=android/features/long-300-slides.pptx
    TYPE[$label]=application/vnd.openxmlformats-officedocument.presentationml.presentation
    SWIPE[$label]="900 760 180 760 200" # sideways, to turn slides
  fi
done

log() { echo "[measure] $*" >&2; }

order() { # round
  local n=${#LABELS[@]} turn=$((($1 - 1) / ${#LABELS[@]})) shift=$((($1 - 1) % ${#LABELS[@]})) i
  local rotated=()
  for ((i = 0; i < n; i++)); do rotated+=("${LABELS[(i + shift) % n]}"); done
  if (( turn % 2 )); then printf '%s\n' "${rotated[@]}" | tac; else printf '%s\n' "${rotated[@]}"; fi
}

# The installed build of each package.
declare -A ACTIVE=()
activate() {
  local pkg=${PKG[$1]}
  [ "${ACTIVE[$pkg]:-}" = "$1" ] && return
  adb install -r -d "$DIR/$1-fixtures.apk" >/dev/null
  adb install -r -d "$DIR/$1.apk" >/dev/null
  ACTIVE[$pkg]=$1
}

open_file() { # label path
  local pkg=${PKG[$1]}
  activate "$1"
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

slow() { # values
  awk -v limit="$SLOW_MS" '/^[0-9]+$/ { n++; if ($1 > limit) s++ } END { print s + 0 " of " n + 0 }' <<<"$1"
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

# Cold start with no file: the empty screen.
launch_empty() { # label
  local pkg=${PKG[$1]}
  activate "$1"
  adb shell am force-stop "$pkg"
  adb logcat -c
  adb shell am start-activity -W -n "$pkg/.MainActivity" | tr -d '\r'
}

QUICK=${QUICK:-${SCREEN_ONLY:-}}
declare -A EMPTY_FIRST=() EMPTY_DRAWN=()
[ -n "${QUICK:-}" ] || for round in $(seq 1 "$ROUNDS"); do
  mapfile -t ordered < <(order "$round")
  for position in "${!ordered[@]}"; do
    label=${ordered[$position]}
    launch_empty "$label" >/dev/null # warm-up
    fully_drawn "$label" 30 >/dev/null
    for _ in $(seq 1 "$STARTS_PER_ROUND"); do
      total=$(launch_empty "$label" | sed -n 's/^TotalTime: *//p')
      drawn=$(fully_drawn "$label" 30)
      log "empty round $round $label (timed $((position + 1)) of ${#ordered[@]}): first frame ${total:-NA} ms, drawn $drawn ms"
      EMPTY_FIRST[$label]+="${total:-NA}"$'\n'
      EMPTY_DRAWN[$label]+="$drawn"$'\n'
    done
    adb shell am force-stop "${PKG[$label]}"
  done
done

# Cold start with the small file.
declare -A FIRST=() DRAWN=()
[ -n "${SCREEN_ONLY:-}" ] || for round in $(seq 1 "$ROUNDS"); do
  mapfile -t ordered < <(order "$round")
  for position in "${!ordered[@]}"; do
    label=${ordered[$position]}
    open_file "$label" "${SMALL[$label]}" >/dev/null # warm-up: the first start compiles and caches
    fully_drawn "$label" 30 >/dev/null
    for _ in $(seq 1 "$STARTS_PER_ROUND"); do
      total=$(open_file "$label" "${SMALL[$label]}" | sed -n 's/^TotalTime: *//p')
      drawn=$(fully_drawn "$label" 30)
      log "round $round $label (timed $((position + 1)) of ${#ordered[@]}): first frame ${total:-NA} ms, drawn $drawn ms"
      # Where each start spent its time (LeanSlidesTiming in MainActivity.kt).
      phases=$(adb logcat -d -s LeanSlidesTiming:I | tr -d '\r' | sed -n 's/.*phase \(.*\) ms$/\1/p' | paste -sd ';' || true)
      [ -z "$phases" ] || log "  phases: $phases"
      FIRST[$label]+="${total:-NA}"$'\n'
      DRAWN[$label]+="$drawn"$'\n'
    done
    adb shell am force-stop "${PKG[$label]}"
  done
done

# The same start, seen from outside: when the band of the screen where the
# slide is first looks as it does once all is still.
adb push "$(dirname "$0")/on-screen.sh" /data/local/tmp/on-screen.sh >/dev/null
adb shell "rm -rf /data/local/tmp/bands && mkdir /data/local/tmp/bands"
declare -A SEEN=()
for round in $(seq 1 "$ROUNDS"); do
  mapfile -t ordered < <(order "$round")
  for label in "${ordered[@]}"; do
    pkg=${PKG[$label]}
    open_file "$label" "${SMALL[$label]}" >/dev/null # warm-up
    fully_drawn "$label" 30 >/dev/null
    for _ in $(seq 1 "$STARTS_PER_ROUND"); do
      adb logcat -c
      captures=$(adb shell sh /data/local/tmp/on-screen.sh "$pkg" "content://$pkg.fixtures/${SMALL[$label]}" "${TYPE[$label]}" 7 $( (( round > 1 )) || echo /data/local/tmp/bands) | tr -d '\r')
      seen=$(awk '{ at[NR] = $1; band[NR] = $2 } END { n = NR; while (n > 1 && band[n - 1] == band[NR]) n--; print (n > 1 ? at[n] : "NA") }' <<<"$captures")
      drawn=$(fully_drawn "$label" 5)
      log "screen round $round $label: slide on the screen $seen ms, said drawn $drawn ms, $(wc -l <<<"$captures") captures, changes: $(awk '$2 != last { printf "%s %s; ", $1, $2; last = $2 }' <<<"$captures")"
      SEEN[$label]+="$seen"$'\n'
    done
    adb shell am force-stop "$pkg"
  done
done

# The pictures the checksums stand for, small, for a person to look at.
rm -rf "$DIR/bands" && adb pull /data/local/tmp/bands "$DIR/bands" >/dev/null
python3 -I "$(dirname "$0")/band-pictures.py" "$DIR"/bands/* >&2

# The large file: time to the first slide or page, then memory once it is shown.
declare -A LARGE_DRAWN=() APP=() RENDERER=() TOTAL=()
[ -n "${SCREEN_ONLY:-}" ] || for round in $(seq 1 "$LARGE_ROUNDS"); do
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
[ -n "${QUICK:-}" ] || for label in "${LABELS[@]}"; do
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
  if [ "$label" != comparison ]; then
    counter=$(adb logcat -d -s LeanSlidesTiming:I | grep -c "rendered slide" || true)
    log "slides drawn during the swipes (rendered lines): $counter"
  fi
  adb shell am force-stop "${PKG[$label]}"
done

# What Google Play delivers per ABI: bundletool's split APKs for one device.
BUNDLETOOL=${BUNDLETOOL:-bundletool.jar}
declare -A ABI_SIZE=()
[ -n "${QUICK:-}" ] || for label in "${LABELS[@]}"; do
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
echo "Cold starts: $ROUNDS rounds of $STARTS_PER_ROUND per app after one warm-up start; every app is timed in every position."
echo
heading="|" rule="| ---"
for label in "${LABELS[@]}"; do heading+=" | ${NAME[$label]}"; rule+=" | ---:"; done
echo "$heading |"
echo "$rule |"
row() { # title, name of the array of values by label
  local -n values=$2
  local line="| $1" label
  for label in "${LABELS[@]}"; do line+=" | ${values[$label]:-NA}"; done
  echo "$line |"
}
cells() { # title, name of the array of value lists by label
  local -n lists=$2
  local -A cell=()
  local label
  for label in "${LABELS[@]}"; do
    cell[$label]="$(median <<<"${lists[$label]:-}") ($(range <<<"${lists[$label]:-}"), n=$(count <<<"${lists[$label]:-}"))"
  done
  row "$1" cell
}
slow_row() { # title, name of the array of value lists by label
  local -n times=$2
  local -A slowed=()
  local label
  for label in "${LABELS[@]}"; do slowed[$label]=$(slow "${times[$label]:-}"); done
  row "$1" slowed
}
[ -n "${QUICK:-}" ] || {
  cells "No file: cold start to first frame, ms" EMPTY_FIRST
  cells "No file: cold start to empty screen drawn, ms" EMPTY_DRAWN
}
row "Small file" SMALL
cells "Cold start to first frame, ms" FIRST
cells "Cold start to first slide or page drawn, ms" DRAWN
slow_row "Starts over $SLOW_MS ms" DRAWN
cells "Slide on the screen, from screen captures, ms" SEEN
slow_row "On the screen after $SLOW_MS ms" SEEN
row "Large file" LARGE
cells "Cold start to first slide or page drawn, ms" LARGE_DRAWN
slow_row "Starts over $SLOW_MS ms" LARGE_DRAWN
cells "App process PSS after opening, KB" APP
cells "WebView renderer PSS, KB" RENDERER
cells "Total PSS, KB" TOTAL
[ -z "${QUICK:-}" ] || exit 0
row "Frames during 20 swipes" FRAMES
row "Janky frames" JANK
row "90th percentile frame time" P90
for abi in arm64-v8a armeabi-v7a x86_64; do
  declare -A SIZE=()
  for label in "${LABELS[@]}"; do SIZE[$label]=${ABI_SIZE["$label|$abi"]:-NA}; done
  row "Download from Google Play, $abi, bytes" SIZE
done
echo
echo "Download size: bundletool split APKs for one device (API 34, 420 dpi, en-US), summed."
