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

- Step 5, pull request #5, merged as f018914. The Google Play listing in
  `store/` and `fastlane/`, the closed-test plan, light, dark and
  right-to-left screenshots from the CI emulator, the site in `site/`
  (no download until a release) and the measured numbers in the README.

## 0.2.0, the phone layout round

Pull requests #9 (two-row top bar, round Slides button, Slides sheet,
settings sheet), #11 (the page's own empty and error screens, the page
starts without a file), #12 (one-row bottom bar like LeanBook's), #13 (the
sheet and thumbnails enter the page on first open, which brought the start
with a file back from a median of 4917 ms toward 0.1.0's), #14 (spec,
README, store text, site and new screenshots) and the version pull request
(#15). Measured numbers, with what is left of the slow starts, are in
`docs/releases/v0.2.0.md`.

## In progress

Step 6, `slides/version-0.1.0`, pull request #6: version 0.1.0, the
release notes (`docs/releases/v0.1.0.md`), `CHANGELOG.md`, and the
"Release files" (`release.yml`) and "Play bundle" (`play-bundle.yml`)
workflows. The README and site change that offers the download is in its
own pull request (#7), to merge only once the release exists. Pull request
#8 fixes the notes beside miniz and pugixml, which still named the
skeleton's library; the tag goes on #8's merge commit.

## Remaining

- The tag v0.1.0 on #8's merge commit, the GitHub release, and the
  "Release files" and "Play bundle" runs, from the maintainer's PC (below).
  Then merge the README and site pull request.
- The repository secrets the two workflows read: `RELEASE_KEYSTORE_BASE64`,
  `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and the variable
  `RELEASE_CERT_SHA256` for "Release files"; `UPLOAD_KEYSTORE_BASE64`,
  `UPLOAD_KEYSTORE_PASSWORD` and `UPLOAD_KEY_ALIAS` for "Play bundle". A run
  without them stops and names the missing one.
- Translations of the strings that exist only on Android (listed in #4).
- The phone checks a person has to do: start time on a real phone,
  gestures, TalkBack, a tablet, opening from Files, Gmail and Drive, and a
  native reader for the Chinese, Japanese and Russian.
- Play Console setup and the closed test (`store/closed-test.md`); these
  need the maintainer's account.

### Release 0.1.0 from a PC

The commit to tag is #8's merge commit (#6 set the version; #8 came
after it). From a clone of this repository, with the GitHub CLI signed in as the maintainer:

```sh
git fetch origin
git checkout "$(git log origin/main -1 --format=%H --grep='(#8)$')"
tail -n +3 docs/releases/v0.1.0.md > /tmp/v0.1.0-notes.txt
git tag -a v0.1.0 -F /tmp/v0.1.0-notes.txt --cleanup=whitespace
git push origin v0.1.0
gh release create v0.1.0 --prerelease \
  --title "LeanSlides for Android 0.1.0: read and present PowerPoint slides on your phone, offline, with no macro able to run" \
  --notes-file docs/releases/v0.1.0.md --verify-tag
gh workflow run release.yml -f tag=v0.1.0
gh workflow run play-bundle.yml -f tag=v0.1.0
```

"Release files" uploads to the existing release `LeanSlides-0.1.0.apk`,
`LeanSlides-0.1.0.aab` and `LeanSlides-0.1.0-debug.apk`, each with a
`.sha256`. "Play bundle" keeps `LeanSlides-0.1.0-play.aab`, signed with
the upload key, as a workflow artifact for 7 days, for upload to Play
Console. The tag's message and the release notes are the 0.1.0 entry of
`CHANGELOG.md`.

### Release 0.2.0 from a PC

The commit to tag is the merge commit of the version pull request (#15).
From a clone of this repository, with the GitHub CLI signed in as the
maintainer:

```sh
git fetch origin
git checkout "$(git log origin/main -1 --format=%H --grep='(#15)$')"
tail -n +3 docs/releases/v0.2.0.md > /tmp/v0.2.0-notes.txt
git tag -a v0.2.0 -F /tmp/v0.2.0-notes.txt --cleanup=whitespace
git push origin v0.2.0
gh release create v0.2.0 --prerelease \
  --title "$(head -n 1 docs/releases/v0.2.0.md | sed 's/^# //')" \
  --notes-file docs/releases/v0.2.0.md --verify-tag
gh workflow run release.yml -f tag=v0.2.0
gh workflow run play-bundle.yml -f tag=v0.2.0
```

## 0.3.0: reopening, Russian and the start

The copied files are now recorded at desktop `v0.4.0` (f881f2e), where
they are byte for byte those of 130f73f. Version code 3.

The tag commit is the merge of the version pull request:

```sh
git fetch origin
git checkout origin/main
tail -n +3 docs/releases/v0.3.0.md > /tmp/v0.3.0-notes.txt
git tag -a v0.3.0 -F /tmp/v0.3.0-notes.txt --cleanup=whitespace
git push origin v0.3.0
gh release create v0.3.0 --prerelease \
  --title "$(head -n 1 docs/releases/v0.3.0.md | sed 's/^# //')" \
  --notes-file docs/releases/v0.3.0.md --verify-tag
gh workflow run release.yml -f tag=v0.3.0
gh workflow run play-bundle.yml -f tag=v0.3.0
```

- A presentation reopens on its last slide (`docs/SPEC.md`, section 9), and
  the interface is in Russian too. The core and the reader page come from a
  desktop commit after v0.3.1. **Before a release, take them from the tag of
  the desktop release that holds it** (`scripts/update-core.sh`, then
  `scripts/make-goldens.sh`, then `docs/ORIGIN.md` and
  `THIRD_PARTY_NOTICES.md`).
- Why 0.2.0 started slowly with a file (trace run 52712998036). The page's
  own work was done in under a second. The rest was the WebView's graphics
  thread building its drawing programs, 40 to 270 ms each without a GPU,
  while the app waited for it. The page went through that for several
  pictures: the start screen, the slide far too large, the slide fitted. Now
  the first picture is the fitted slide.
- The two groups of start times came from the timed point. Android's "Fully
  drawn" comes before the picture is on the screen, sometimes by more than
  two seconds, and it fell before or after the slow drawing by chance.
  `scripts/on-screen.sh` therefore looks at the screen itself.

Small file, 18 cold starts each, API 34 emulator, captures about 250 ms
apart (run 52753739723). Medians, ms from the start command, with the range:

| | main before | the same, second copy | now |
| --- | ---: | ---: | ---: |
| Slide on the screen at its right size | 4880 (2360 to 5190) | 4915 (4720 to 5380) | 2580 (2200 to 4570) |
| Slide on the screen at any size | 2595 (1970 to 4830) | 2620 (2380 to 4570) | 2580 (2200 to 4570) |

So the slide is not there sooner; the wait at a wrong size is gone. What
Android reports (run 52739991025, 36 and 12 starts each): small file 1757,
1790 and 949 ms; 300 slides 1705, 2075 and 872 ms; total PSS 124,205,
124,304 and 123,865 KB. The large file has not been measured on the screen.

## Known gaps

- On the emulator a slide still takes about 2.6 s to be on the screen after
  a cold start. Most of that is the WebView's graphics thread building its
  drawing programs, which every new process does again.
- Branches left on GitHub because deleting them from here was refused:
  `slides/probe-*`, `slides/tail-*`, `slides/mut-*`, `slides/measure-trace`,
  `slides/design-before`, `slides/design-tests`, `slides/empty-red`,
  `slides/empty-page`, `slides/bottom-bar`.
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
