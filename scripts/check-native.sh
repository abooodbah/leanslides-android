#!/usr/bin/env bash
# The checks of the shipped core that run on a computer, not a phone:
#  1. the copied files match third_party/desktop-files.sha256;
#  2. the Android test decks come out of scripts/make-test-decks.py unchanged;
#  3. the desktop's core, model and reading position tests pass on the copy;
#  4. the copy answers every committed test file exactly as golden/ says;
#  5. with ASan and UBSan, the damaged-file run (native-tests/DamagedFiles.cpp)
#     finds no crash, leak or undefined behaviour.
#
#   scripts/check-native.sh [--no-sanitizers]
set -euo pipefail
cd "$(dirname "$0")/.."
root="$PWD"
out="$root/build/native"
mkdir -p "$out"

echo "== 1. copied desktop files"
sha256sum --quiet -c <(grep -v '^#' third_party/desktop-files.sha256)

echo "== 2. generated test decks"
rm -rf "$out/decks"
python3 -I scripts/make-test-decks.py "$out/decks"
python3 -I scripts/compare-decks.py fixtures/android "$out/decks"

echo "== 3. desktop core, model and host logic tests"
cmake -S native-tests -B "$out/plain" -G Ninja -DCMAKE_BUILD_TYPE=None >/dev/null
cmake --build "$out/plain"
"$out/plain/core_tests"
"$out/plain/model_tests"
"$out/plain/places_tests"
"$out/plain/host_logic_tests"

echo "== 4. goldens"
cd fixtures
mapfile -t files < <(find . -type f ! -name '*.py' | sed 's|^\./||' | LC_ALL=C sort)
cd "$root"
rm -rf "$out/golden"
"$out/plain/golden-writer" fixtures "$out/golden" "${files[@]}"
diff -r golden "$out/golden"
echo "${#files[@]} files answer as the desktop core does"

if [ "${1:-}" = "--no-sanitizers" ]; then exit 0; fi
echo "== 5. damaged files with sanitizers"
cmake -S native-tests -B "$out/sanitized" -G Ninja -DCMAKE_BUILD_TYPE=None -DLEANSLIDES_SANITIZE=ON >/dev/null
cmake --build "$out/sanitized"
"$out/sanitized/core_tests"
"$out/sanitized/model_tests"
"$out/sanitized/places_tests"
"$out/sanitized/damaged-files" fixtures "${files[@]}"
