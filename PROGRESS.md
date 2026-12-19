# Progress

Updated with every merge. The next session starts here.

## The request

Build LeanSlides for Android, a read-only viewer for PowerPoint files, from
desktop LeanSlides v0.2.0 (core and reader page) and the LeanDoc Android
v0.4.0 skeleton, in six pull requests, each tests first. See
`docs/SPEC.md` for the phone decisions and `docs/ORIGIN.md` for where each
file comes from.

## Plan

| Step | Branch | What |
| --- | --- | --- |
| 1 | `slides/skeleton` | Renamed project, CI on API 26 and 34, licence notices, ORIGIN, SPEC, this file, empty screen with an Open button |
| 2 | `slides/core` | Desktop core built with the NDK, JNI, byte-identical output test, damaged files |
| 3 | `slides/reading` | Reader page, host addresses and refusals, Open with, safety tests, slides, thumbnails, notes, links, measurements |
| 4 | `slides/phone` | Present, Find, copy, open in another app, themes, languages, settings sheet |
| 5 | `slides/store` | Store text and graphics, fastlane, site, README with numbers |
| 6 | `slides/version-0.1.0` | Version 0.1.0, release notes, changelog, tag commands; README and site download change in its own open pull request |

## Done

- Step 1, pull request #1, merged as 52eddc9. 8 JVM tests, 6 instrumented
  tests on API 26 and API 34.

- Step 2, pull request #2, merged as d8f4433. The desktop core built with
  the NDK; 32 golden answers byte for byte on the host and on the x86_64
  emulator; 14,772 damaged copies opened under ASan and UBSan with no
  failure.

- Step 3, pull request #3, merged as f8f0661. The desktop reader page in
  the system WebView; deck addresses answered by the core through the
  desktop's DeckUrl.h; Open with, Share and the Open button; 64 MB limit;
  the measure job next to LeanDoc Android 0.4.0.

## In progress

Step 4, `slides/phone`, pull request #4: presenting, Find, copy, Open in
another app, themes, languages and the settings sheet with the version.

## Remaining

Steps 5 and 6.

## Known gaps

- The branch `slides/mutation-check` (used for two CI mutation runs in step
  1) is still on GitHub; deleting it from here was refused.
- Merge commits made through the API have GitHub as committer.

## Measured numbers

Step 2 (CI, release build): APK 1,388,319 bytes; libleanslides.so
uncompressed 501,000 (arm64-v8a), 319,268 (armeabi-v7a), 524,528 (x86_64).

Step 3, measure job on the API 34 emulator (x86_64, WebView 113, no GPU),
next to LeanDoc Android 0.4.0 built from its tag, run 50460004128. Medians:

| | LeanSlides | LeanDoc 0.4.0 |
| --- | ---: | ---: |
| Cold start to first slide or page drawn, small file, ms | 1103 (890 to 1926) | 1836 (1573 to 1984) |
| Same, 300-slide or 300-page file, ms | 1708 | 3532 |
| Total PSS after opening the large file, KB | 127,933 | 160,838 |
| Download from Google Play, arm64-v8a, bytes | 750,660 | 1,016,579 |

The small-file start is spread over two clusters (about 0.9 s and 1.8 s);
the run before, on the same app code, gave a median of 1804 ms against
1844 ms. Jank numbers are not useful on this emulator: both apps show
nearly 90% janky frames without a GPU.

## Decisions made

- Branches start with `slides/`.
- The oldest WebView supported is 88 (docs/SPEC.md section 7).
- MIME types for the macro-enabled files are declared as registered and in
  lower case, with lint's lower-case check switched off for those filters.
- The JVM tests always run (`outputs.upToDateWhen { false }`): they read
  files Gradle does not track, and a stale pass hid every mutation once.
- The core is compiled with `-O2 -ffp-contract=off` on every build type, on
  the phone and in the host checks, so slide numbers round as on the
  desktop.
- Files over 64 MiB are refused on the phone (the desktop allows 512 MiB):
  the file and the core's parts share one app heap.
- The reader page is the desktop's, unchanged; the app adds one script and
  one stylesheet as it serves `reader.html` (docs/ORIGIN.md).
- JSON crosses JNI as UTF-8 bytes, never as Java strings, so the bytes are
  exactly the desktop core's.
