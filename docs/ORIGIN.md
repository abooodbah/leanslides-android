# Where the files come from

LeanSlides for Android is made from two repositories by the same author. Both
are read only from here; nothing is changed in them.

| Source | Tag or commit | What it gives |
| --- | --- | --- |
| [abooodbah/leandoc-android](https://github.com/abooodbah/leandoc-android) | `v0.4.0` (b43656a) | The Android skeleton: Gradle setup, NDK and CMake setup, the JNI pattern, the WebView host, CI, measurement and mutation scripts, store and site layout |
| [abooodbah/leanslides](https://github.com/abooodbah/leanslides) | `v0.2.0` (e88017b) | The presentation core (`src/core/`), the reader page (`assets/`), the host contract (`docs/HOST.md`, `src/windows/DeckUrl.h`, `HostJson.h`), the tests and fixture generators, the icon |

Files are ported from the tag named above, never from a later `main`.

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

## From desktop LeanSlides (v0.2.0)

| File here | File there | Changes |
| --- | --- | --- |
| `app/src/main/res/drawable/ic_launcher_foreground.xml` | `site/assets/leanslides-icon.svg` | drawn as a vector without its dark square |
| `app/src/main/res/values-zh-rCN/strings.xml`, `values-ja/strings.xml` | `assets/i18n.js` | the same words for the same keys |

The core, the reader page, the host contract and the tests come in the next
steps. `scripts/update-core.sh` (with the core) copies them from a desktop
checkout, so a later desktop release can be brought in the same way.

## Not at the tag

`docs/HOST.md` names `macos/src/LSSchemeHandler.mm` as a second host on the
same contract. That file is not in `v0.2.0`; it was added on the desktop's
`main` later. It was read there as a reference only. Nothing is copied from
it.
