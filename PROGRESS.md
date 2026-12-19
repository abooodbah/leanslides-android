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

Nothing merged yet.

## In progress

Step 1, `slides/skeleton`.

## Remaining

Steps 2 to 6.

## Known gaps

None recorded yet.

## Measured numbers

None yet. Measurement starts with the reader page (step 3).

## Decisions made

- Branches start with `slides/`.
- The oldest WebView supported is 88 (docs/SPEC.md section 7).
- MIME types for the macro-enabled files are declared as registered and in
  lower case, with lint's lower-case check switched off for those filters.
