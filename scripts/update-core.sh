#!/usr/bin/env bash
# Copies the desktop files the app uses, unchanged, and records each copy's
# SHA-256 in third_party/desktop-files.sha256. Nothing here is edited by hand:
# to take a newer desktop core, run this on a checkout of the new tag, then
# scripts/make-goldens.sh on the same checkout.
#
#   scripts/update-core.sh DESKTOP_CHECKOUT
#
# A plain export (no .git) is accepted with DESKTOP_COMMIT=<short commit>.
set -euo pipefail

here="$(cd "$(dirname "$0")/.." && pwd)"
desktop="$(cd "${1:?usage: update-core.sh DESKTOP_CHECKOUT}" && pwd)"
if git -C "$desktop" rev-parse >/dev/null 2>&1; then
  commit="$(git -C "$desktop" rev-parse --short=7 HEAD)"
  tag="$(git -C "$desktop" describe --tags --exact-match 2>/dev/null || echo "$commit")"
  [ -z "$(git -C "$desktop" status --porcelain)" ] || { echo "desktop checkout has local changes" >&2; exit 1; }
else
  commit="${DESKTOP_COMMIT:?not a git checkout; set DESKTOP_COMMIT}"
  tag="${DESKTOP_TAG:-$commit}"
fi

# desktop path -> path here (a folder ends in /)
copies=(
  "src/core/*.cpp:app/src/main/cpp/core/"
  "src/core/*.h:app/src/main/cpp/core/"
  "third_party/miniz/miniz.c:app/src/main/cpp/third_party/miniz/"
  "third_party/miniz/miniz.h:app/src/main/cpp/third_party/miniz/"
  "third_party/miniz/LICENSE:app/src/main/cpp/third_party/miniz/"
  "third_party/pugixml/pugixml.cpp:app/src/main/cpp/third_party/pugixml/"
  "third_party/pugixml/pugixml.hpp:app/src/main/cpp/third_party/pugixml/"
  "third_party/pugixml/pugiconfig.hpp:app/src/main/cpp/third_party/pugixml/"
  "third_party/pugixml/LICENSE.md:app/src/main/cpp/third_party/pugixml/"
  "src/windows/DeckUrl.h:app/src/main/cpp/windows/"
  "assets/*:app/src/main/assets/reader/"
  "assets/fonts/*:app/src/main/assets/reader/fonts/"
  "THIRD_PARTY_NOTICES.md:third_party/desktop/"
  "tests/hosts/HostLogicTests.cpp:native-tests/desktop/hosts/"
  "src/windows/ContextMenu.h:native-tests/desktop/windows/"
  "src/windows/EditorChoice.h:native-tests/desktop/windows/"
  "src/windows/HostJson.h:native-tests/desktop/windows/"
  "src/windows/TestHooks.h:native-tests/desktop/windows/"
  "src/windows/WebViewStart.h:native-tests/desktop/windows/"
  "tests/core/CoreTests.cpp:native-tests/desktop/"
  "tests/core/ModelTests.cpp:native-tests/desktop/"
  "tests/core/PlacesTests.cpp:native-tests/desktop/"
  "tests/core/TestZip.cpp:native-tests/desktop/"
  "tests/core/TestZip.h:native-tests/desktop/"
  "tests/hosts/fixtures/*:fixtures/desktop/tests/hosts/fixtures/"
  "docs/images/screenshot-source/community-garden-plan.pptx:fixtures/desktop/docs/images/screenshot-source/"
  "docs/images/screenshot-source/make-demo-deck.py:fixtures/desktop/docs/images/screenshot-source/"
)

rm -rf "$here/app/src/main/cpp/core" "$here/app/src/main/cpp/windows" "$here/app/src/main/assets/reader"
# The README beside each vendored library is this app's own file; keep it.
find "$here/app/src/main/cpp/third_party" -type f ! -name README.md -delete 2>/dev/null || true
list="$(mktemp)"
trap 'rm -f "$list"' EXIT
for copy in "${copies[@]}"; do
  pattern="${copy%%:*}"
  target="${copy#*:}"
  mkdir -p "$here/$target"
  found=0
  for source in "$desktop"/$pattern; do
    [ -f "$source" ] || continue
    cp "$source" "$here/$target"
    echo "$target$(basename "$source")" >> "$list"
    found=1
  done
  [ "$found" = 1 ] || { echo "nothing matches $pattern in the desktop checkout" >&2; exit 1; }
done

{
  echo "# Copied unchanged from github.com/abooodbah/leanslides at $tag ($commit)"
  echo "# by scripts/update-core.sh. Check with: sha256sum -c <(grep -v '^#' third_party/desktop-files.sha256)"
  cd "$here"
  LC_ALL=C sort -u "$list" | xargs sha256sum
} > "$here/third_party/desktop-files.sha256"
echo "copied $(LC_ALL=C sort -u "$list" | wc -l) files from $tag ($commit)"
