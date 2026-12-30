#!/usr/bin/env bash
# Writes golden/<fixture>.txt: what the desktop core answers for
# every committed test file (index, each slide, details, each picture's
# type, size and CRC-32). The Android core must answer byte for byte the same.
#
#   scripts/make-goldens.sh DESKTOP_CHECKOUT
#
# DESKTOP_CHECKOUT is a checkout of github.com/abooodbah/leanslides at the
# commit the shipped copies come from (the first line of
# third_party/desktop-files.sha256). The script refuses any other commit. It compiles the
# desktop's own src/core with the same options as the app (-O2,
# -ffp-contract=off), so a difference can only come from the copied sources.
set -euo pipefail

here="$(cd "$(dirname "$0")/.." && pwd)"
desktop="$(cd "${1:?usage: make-goldens.sh DESKTOP_CHECKOUT}" && pwd)"
expected="$(sed -n '1s/.*(\(.*\))$/\1/p' "$here/third_party/desktop-files.sha256")"
[ -n "$expected" ] || { echo "third_party/desktop-files.sha256 names no commit" >&2; exit 1; }
if [ -d "$desktop/.git" ] || git -C "$desktop" rev-parse >/dev/null 2>&1; then
  commit="$(git -C "$desktop" rev-parse --short=7 HEAD)"
  [ "$commit" = "$expected" ] || { echo "desktop checkout is at $commit, not at $expected" >&2; exit 1; }
  [ -z "$(git -C "$desktop" status --porcelain -- src third_party)" ] || { echo "desktop checkout has local changes" >&2; exit 1; }
elif [ "${DESKTOP_COMMIT:-}" != "$expected" ]; then
  echo "not a git checkout; set DESKTOP_COMMIT=$expected if it is an export of that commit" >&2
  exit 1
fi

build="$(mktemp -d)"
trap 'rm -rf "$build"' EXIT
flags=(-std=c++17 -O2 -ffp-contract=off -DMINIZ_NO_STDIO -DMINIZ_NO_TIME
  -DMINIZ_NO_ARCHIVE_WRITING_APIS -DMINIZ_NO_ZLIB_COMPATIBLE_NAMES
  -DPUGIXML_NO_EXCEPTIONS -DPUGIXML_NO_XPATH
  -I"$desktop/src" -isystem "$desktop/third_party/miniz" -isystem "$desktop/third_party/pugixml")
objects=()
for source in "$desktop"/src/core/*.cpp "$here/native-tests/GoldenWriter.cpp"; do
  object="$build/$(basename "$source").o"
  c++ "${flags[@]}" -c "$source" -o "$object" &
  objects+=("$object")
done
cc -O2 -w -DMINIZ_NO_STDIO -DMINIZ_NO_TIME -DMINIZ_NO_ARCHIVE_WRITING_APIS \
  -DMINIZ_NO_ZLIB_COMPATIBLE_NAMES -c "$desktop/third_party/miniz/miniz.c" -o "$build/miniz.o" &
c++ "${flags[@]}" -w -c "$desktop/third_party/pugixml/pugixml.cpp" -o "$build/pugixml.o" &
wait
c++ -o "$build/golden-writer" "${objects[@]}" "$build/miniz.o" "$build/pugixml.o"

cd "$here/fixtures"
mapfile -t files < <(find . -type f ! -name '*.py' | sed 's|^\./||' | LC_ALL=C sort)
rm -rf "$here/golden"
"$build/golden-writer" "$here/fixtures" "$here/golden" "${files[@]}"
echo "wrote ${#files[@]} goldens from desktop $expected"
