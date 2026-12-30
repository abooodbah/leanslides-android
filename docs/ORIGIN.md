# Where the files come from

LeanSlides for Android is made from two repositories by the same author. Both
are read only from here; nothing is changed in them.

| Source | Tag or commit | What it gives |
| --- | --- | --- |
| [abooodbah/leandoc-android](https://github.com/abooodbah/leandoc-android) | `v0.4.0` (b43656a) | The Android skeleton: Gradle setup, NDK and CMake setup, the JNI pattern, the WebView host, CI, measurement and mutation scripts, store and site layout |
| [abooodbah/leanslides](https://github.com/abooodbah/leanslides) | 6ff68d1, a commit after `v0.3.1` | The presentation core (`src/core/`), the reader page (`assets/`), the host contract (`docs/HOST.md`, `src/windows/DeckUrl.h`, `HostJson.h`), the tests and fixture generators, the icon |

Files are ported from the tag or commit named above, never from a later
`main`. The desktop commit is to be replaced by the tag of the desktop
release that holds it.

## From the skeleton (leandoc-android v0.4.0)

Each file below was copied and renamed: package `io.github.abooodbah.leanslides`,
app name LeanSlides, its own strings, icon and settings. A unit test
(`RepositoryTextTest`) fails if any file outside a short list still names the
skeleton app.

| File here | File there | Changes |
| --- | --- | --- |
| `gradlew`, `gradlew.bat`, `gradle/wrapper/*`, `gradle.properties`, `.gitignore` | same | none |
| `settings.gradle.kts`, `build.gradle.kts` | same | project name; the measurement module comes later |
| `app/build.gradle.kts` | same | package, version, no reader assets yet |
| `app/proguard-rules.pro` | same | keep rules come with the native code |
| `app/src/main/AndroidManifest.xml` | same | PowerPoint types and extensions instead of Word ones |
| `app/src/main/res/values*/themes.xml`, `colors.xml` | same | theme name |
| `app/src/main/res/mipmap-anydpi/ic_launcher.xml` | same | none |
| `app/src/main/kotlin/.../MainActivity.kt` | same | only the window insets and the file picker so far |
| `app/src/test/.../ManifestTest.kt` | same | PowerPoint types |
| `app/src/androidTest/.../LaunchTest.kt` | same | PowerPoint types, Open button |
| `.github/workflows/ci.yml` | same | build and emulator jobs; measurement comes with the reader |
| `scripts/ci-summary.py` | same | none |
| `scripts/check-store-graphics.py`, `scripts/test_check_store_graphics.py`, `scripts/fetch-screenshots.sh` | same | none, except a comment in `fetch-screenshots.sh` |
| `scripts/screenshots.sh` | same | three captures in one run (light, dark, right to left), decks from the test file provider, a swipe to the second slide |
| `tools/store-graphics/make.py` | same | any square viewport and the pivot of a group in the launcher icon; the LeanSlides blue; copies to fastlane and makes the site images |
| `store/*.md`, `store/*.txt`, `fastlane/metadata/android/en-US/*` | same | written for LeanSlides; the layout and the questions are the skeleton's |
| `site/index.html`, `site/styles.css`, `site/validate.mjs`, `site/robots.txt`, `site/sitemap.xml`, `site/site.webmanifest`, `site/.nojekyll` | same | LeanSlides text; three screenshots; no sign-up and no download until a release exists (`RELEASED` in `validate.mjs`) |
| `.github/workflows/pages.yml` | same | deploys only when run by hand |
| `.github/workflows/release.yml`, `.github/workflows/play-bundle.yml` | same | LeanSlides file names; no empty comparison app and no phone test files in the release |
| `.github/workflows/ci.yml` (`store-graphics`, `screenshots` jobs) | same | one screenshots job for `slides/store` branches |

## From desktop LeanSlides

| File here | File there | Changes |
| --- | --- | --- |
| `app/src/main/res/drawable/ic_launcher_foreground.xml` | `site/assets/leanslides-icon.svg` | drawn as a vector without its dark square |
| `app/src/main/res/values-zh-rCN/strings.xml`, `values-ja/strings.xml` | `assets/i18n.js` | the same words for the same keys |

| `app/src/main/cpp/core/*` | `src/core/*` (not its `CMakeLists.txt`) | none |
| `app/src/main/cpp/third_party/miniz/*`, `pugixml/*` | `third_party/miniz/*`, `third_party/pugixml/*` | none, except each `README.md`, which names the `leanslides` library this app builds and is not replaced by `scripts/update-core.sh` |
| `native-tests/desktop/*` | `tests/core/CoreTests.cpp`, `ModelTests.cpp`, `PlacesTests.cpp`, `TestZip.cpp`, `TestZip.h` | none |
| `fixtures/desktop/tests/hosts/fixtures/*` | `tests/hosts/fixtures/*` | none |
| `fixtures/desktop/docs/images/screenshot-source/*` | `docs/images/screenshot-source/community-garden-plan.pptx`, `make-demo-deck.py` | none |
| `app/src/main/assets/reader/*` | `assets/*` (the reader page, `presets.json`, fonts, icon) | none |
| `app/src/main/cpp/windows/DeckUrl.h` | `src/windows/DeckUrl.h` | none; the JNI `serve` call uses it as the desktop host does |
| `native-tests/desktop/hosts/HostLogicTests.cpp` | `tests/hosts/HostLogicTests.cpp` | none |
| `native-tests/desktop/windows/*` | `src/windows/ContextMenu.h`, `EditorChoice.h`, `HostJson.h`, `TestHooks.h`, `WebViewStart.h` | none; only the host logic tests use them |
| `third_party/desktop/THIRD_PARTY_NOTICES.md` | `THIRD_PARTY_NOTICES.md` | none |

`scripts/update-core.sh DESKTOP_CHECKOUT` makes these copies and writes
`third_party/desktop-files.sha256`. CI checks every copy against it. To take
a later desktop release, run it on that release's checkout, then
`scripts/make-goldens.sh` on the same checkout, and review the golden diff.

The desktop's test decks are used as committed there, checked by SHA-256,
not made again here: the desktop made them on Windows, and the same script
on Linux writes a different ZIP "made by" field. The Android-only decks in
`fixtures/android/` are made by `scripts/make-test-decks.py`; CI makes them
again and compares entry by entry.

The app's own native build files are new: `app/src/main/cpp/CMakeLists.txt`
and `app/src/main/cpp/jni/`. They follow the skeleton's pattern (one shared
library, a version script that exports only `JNI_OnLoad`, natives registered
by name) but none of the skeleton's native code is used.

The reader page is served unchanged. `ReaderAssets.page` adds two lines to
`reader.html` as it is served: the app's stylesheet after `reader.css` and
the app's script before the first reader script. Those two files are new and
are the only page code written for Android:

- `app/src/main/assets/android/android-host.js` gives the page the
  `window.chrome.webview` object it expects from WebView2, over a
  `WebMessagePort`; sets the page language from `?lang=`; turns a sideways
  swipe on the slide into the arrow keys; shows the app's own failure
  messages (file too large, out of memory, cannot read); adds the words the
  desktop lacks ("Open in another app", the version line in the settings,
  both in English in every language); and names the language that follows
  the phone with the desktop's own word for the system theme instead of
  "Same as Windows".
- `app/src/main/assets/android/android.css` puts the thumbnails in a strip
  under the slide on narrow screens, keeps the file name on a phone, shows
  the version under the settings, hides the keyboard shortcuts on touch
  screens and makes touch targets 44 px.

The address rules (`ReaderAssets.assetPath`, the content types, 404 for
everything else, the `nosniff` and `no-store` headers) follow
`src/windows/App.cpp` at the tag.

## Not copied

`docs/HOST.md` names `macos/src/LSSchemeHandler.mm` as a second host on the
same contract. It was read there as a reference only. Nothing is copied from it.
