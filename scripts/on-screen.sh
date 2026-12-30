#!/system/bin/sh
# Runs on the emulator, pushed there by measure.sh: starts a file and takes
# screen captures until it has settled. Prints one line per capture: ms from
# the start command to the beginning of the capture, and a checksum of a band
# across the middle of the screen, where the slide is. Nothing here asks the
# app; it is what a person would see.
#
#   sh on-screen.sh PACKAGE URI TYPE SECONDS [FOLDER]

# Android's sh counts in 32 bits, too few for the ms of a date: the time since
# the emulator started, which has two decimals, does.
now() {
  read -r up _ < /proc/uptime
  echo $((${up%.*} * 1000 + 1${up#*.} * 10 - 1000))
}

am force-stop "$1"
begun=$(now)
am start-activity -n "$1/.MainActivity" -a android.intent.action.VIEW -d "$2" -t "$3" \
  --grant-read-uri-permission >/dev/null 2>&1 &
for _ in $(seq 1 400); do
  at=$(($(now) - begun))
  # 16 bytes of header, then 1080 x 2400 pixels of 4 bytes: rows 1000 to 1500.
  screencap | tail -c +4320017 | head -c 2160000 > /data/local/tmp/band
  band=$(md5sum < /data/local/tmp/band | cut -c1-8)
  # With a fifth argument, one copy of every picture seen is kept there.
  [ -z "$5" ] || [ -f "$5/$band" ] || cp /data/local/tmp/band "$5/$band"
  echo "$at $band"
  [ "$at" -gt $(($4 * 1000)) ] && break
  sleep 0.03
done
