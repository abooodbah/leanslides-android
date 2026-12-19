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

- Step 4, pull request #4, merged as bacd0dd. The phone menu, previous and
  next buttons, Find's match buttons, pinch and double tap, landscape
  shows, back that closes what is open first, Open in another app, the
  version in the settings and the System language word. 32 JVM tests; 53
  instrumented tests (API 34: 52 passed, 1 skipped; API 26: 16 passed, 37
  skipped for WebView 69). 14 emulator mutations and 1 JVM mutation, all
  killed.

## In progress

Step 5, `slides/store`, pull request #5: the Google Play listing in
`store/` and `fastlane/`, the closed-test plan, screenshots from the CI
emulator, the site in `site/` and the measured numbers in the README.

## Remaining

Step 6: version 0.1.0, release notes, changelog, the tag and release
commands here, and the README and site download change in its own open pull
request.

## Known gaps

- The branch `slides/mutation-check` (used for two CI mutation runs in step
  1) is still on GitHub; deleting it from here was refused.
- Merge commits made through the API have GitHub as committer.
- Find marks matches with the CSS Custom Highlight API (WebView 105). On
  WebView 88 to 104 it moves to each match without marking it.
- Every reader test is skipped on the API 26 emulator (WebView 69).
- On the CI emulator an injected gesture sometimes never reaches the page.
  The test helpers check the page's own record of input and send a gesture
  again, at most three times, only when the page saw none of it.
- Not yet tried on a real phone: start time, gestures, TalkBack, a tablet,
  opening from Files, Gmail and Drive, and a native reader for the Chinese
  and Japanese.
- GitHub Pages is not turned on for this repository; the site deploys only
  when the Pages workflow is run by hand after that.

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

Step 4, two runs on the same app code, because the runner moves the times
(runs 50466606462 and 50472310887). Medians, LeanSlides against LeanDoc
Android 0.4.0: small file drawn 2330 against 2580 ms and 1283 against
1472 ms; 300-slide file 2289 against 4893 ms and 1605 against 3152 ms;
total PSS 126,830 against 158,020 KB and 127,915 against 159,945 KB;
download 757,004 (arm64-v8a), 573,978 (armeabi-v7a) and 780,105 (x86_64)
bytes against 1,016,579, 826,945 and 1,046,296.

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
- Every phone control drives the desktop page's own button or keyboard
  shortcut; the reader code is not changed.
- Back goes to the page only while it has something open
  (`OnBackInvokedCallback` on API 33 and later).
- Until a release exists, the site and README offer nothing to install
  (`RELEASED = false` in `site/validate.mjs`).
