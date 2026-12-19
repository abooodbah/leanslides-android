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

## In progress

Step 2, `slides/core`, pull request #2.

## Remaining

Steps 3 to 6.

## Known gaps

- The branch `slides/mutation-check` (used for two CI mutation runs in step
  1) is still on GitHub; deleting it from here was refused.
- Merge commits made through the API have GitHub as committer.

## Measured numbers

None yet. Measurement starts with the reader page (step 3).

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
- JSON crosses JNI as UTF-8 bytes, never as Java strings, so the bytes are
  exactly the desktop core's.
