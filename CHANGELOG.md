# Changelog

All notable changes to LeanSlides for Android. The project follows semantic
versioning. Each entry is also the text of that version's GitHub release,
in `docs/releases/`.

## [Unreleased]

## [0.3.0] - 2026-12-30

A presentation now reopens on the slide you left it on, and the interface is
also in Russian. The core and the reader page are those of desktop
LeanSlides 0.4.0. It is still a pre-release: it has not been tried on a real
phone yet, and it is not public on Google Play.

### Added

- A presentation reopens on the slide it was left on, also after the app was
  closed or Android ended it. It is found again when it comes from another
  app or under another name, and in most cases after it was edited. Present
  works as before. The app keeps two hashes, a slide number and a time for
  each of the last 1,000 presentations, on the phone only: no file names and
  nothing from the slides. "Forget all reading positions" in the settings
  deletes them. The rules are in `docs/SPEC.md`, section 9.
- The interface in Russian: it follows the phone, or you pick it in the
  settings. The words are the desktop's.

### Changed

- A file opens straight on its slide, at the right size. Before, the start
  screen showed first, then the slide far too large, and only then the slide
  fitted to the screen. A file that takes long to arrive still shows the
  page with its Open button meanwhile.
- The slides are drawn as before.

### Measured

On the CI emulator (API 34, x86_64, no GPU), a small file, 18 cold starts
each (run 52753739723). Time until the slide is on the screen at its right
size, median with the range: 4880 ms (2360 to 5190) before these changes,
2580 ms (2200 to 4570) after them. These are emulator numbers, not phone
numbers.

## [0.2.0] - 2026-12-20

A new phone layout, to match LeanBook and LeanDoc Android 0.4.0. The
slides, the core and the reader page are the same as in 0.1.0; what changed
is how the controls are placed on a phone, and that the page now starts
with the app. The new layout applies to pages up to 760 px wide only. It is
still a pre-release: it has not been tried on a real phone yet, and it is
not on Google Play.

### Changed

- The top bar has two rows. The first holds the file name, the theme dot,
  Settings, Open in another app and Open. The second holds Find and the
  Notes, Copy and Present buttons as small icon buttons.
- The three-dot menu is gone. Every action in it has a button of its own.
- The strip of thumbnails under the slide is gone. A round button above the
  bottom bar opens a Slides sheet with the thumbnails in two columns; tap
  one to go to that slide. The thumbnails are drawn only as they come into
  view, and nothing for them is placed in the page until the sheet is first
  opened.
- Settings is a bottom sheet.
- The bottom bar is one row: previous, the slide position, next, built like
  LeanBook's.
- The empty screen and the error screens are the reader page's own, under
  the same two-row top bar, as in LeanDoc Android. The page starts when the
  app starts, with or without a file, so a launch without a file now starts
  a WebView too.
- Swipe, pinch, double tap, rotation, long-press select, notes and Present
  work as before.

### Fixed

- Opening a file was slower after the layout change than in 0.1.0, because
  the sheet and its thumbnails were in the page at start. They are now added
  on first use. See Measured for what is left.

### Measured

On the CI emulator (API 34, x86_64, no GPU), release builds, turns taken
with the order flipped every round, next to 0.1.0 and LeanDoc Android 0.4.0.
These are emulator numbers, not phone numbers. Medians, with the range in
brackets.

- First slide of a small file, run 50571202788: 0.1.0 2085 ms (995 to
  2543), this version 1791 ms (1032 to 5423), LeanDoc 2342 ms (1143 to
  2564), 18 starts each.
- The same measurement is noisy on this emulator. In a run of 30 starts
  each of 0.1.0 and this code (run 50569272041), 0.1.0 took 1293 ms (951 to
  2204) and this code 2226 ms (846 to 4216). Starts over 4 s: 1 of 30 here,
  0 of 30 for 0.1.0. Starts over 3 s: 8 of 30 and 0 of 30. Before the
  sheet was added to the page on first use, the first run had 4917 ms as the
  median.
- A third run (run 50573910203), 18 starts each: 0.1.0 1293 ms (792 to
  1701), this version 1549 ms (685 to 3143), LeanDoc 1539 ms (1267 to
  1746).
- Two more probes did not find what is left: without the round button the
  median was 2283 ms against 1679 ms for 0.1.0 in the same run, and
  without the code that watches tall slides it was 3857 ms against 1695 ms.
  The cause of the slower starts that remain is not known. LeanBook 0.1.0
  showed the same two groups of start times on this emulator's software
  GPU.
- A Google Play download on arm64-v8a is 760,893 bytes (0.1.0: 756,924;
  LeanDoc: 1,016,579); armeabi-v7a 577,867 (573,898); x86_64 783,994
  (780,025).
- Start with no file, first frame: 846 ms (611 to 1031) against 910 ms for
  0.1.0 and 845 ms for LeanDoc.

### Limits

- Same as 0.1.0: files up to 64 MB, Android System WebView 88 or later, no
  animations or transitions.
- Some of the app's own messages have no desktop translation and stay in
  English.

## [0.1.0] - 2026-12-19

The first release of LeanSlides for Android. It opens PowerPoint files on a
phone with the reader page and C++ core of desktop LeanSlides 0.2.0, so a
slide is drawn the same way as on a computer. It is a pre-release: it has
not been tried on a real phone yet, and it is not on Google Play.

### Added

- Opens `.pptx`, `.ppsx` and `.potx` files, and the macro-enabled `.pptm`,
  `.ppsm` and `.potm` files, from Files, a mail attachment or a browser
  download with "Open with", by sharing a file to LeanSlides, or with the
  Open button. Files that arrive as generic binary data or with a wrong
  name are matched by their extension, and the core decides by content
  what a file is.
- One slide at a time, fitted to the screen. Swipe, or use the previous and
  next buttons under the slide. Pinch to zoom; a double tap fits the slide
  again. Turning the phone keeps the current slide.
- Thumbnails in a strip under the slide, drawn only as they come into view.
  Tap one to go to it.
- Present: full screen in landscape with the system bars hidden. A tap or a
  swipe moves on; back ends the show.
- Speaker notes under the slide, shown or hidden from the menu.
- Find in every slide and its notes, with next and previous match buttons.
- Copy the text of a slide from the menu.
- Open in another app hands the file to another viewer or editor through
  Android's chooser.
- Five themes (System, Light, Dark, Dim, Dusk) and the interface in
  English, Simplified Chinese and Japanese, with the desktop's words, set
  from a settings sheet that also shows the version. There is no update
  check.
- Charts, SmartArt, video, audio and linked pictures show the picture the
  file stores for them, or a labelled box where there is none, as on the
  desktop.
- A legacy `.ppt`, an `.odp`, an encrypted file or a damaged file gets the
  desktop's plain message, with a button to open it in another app.

### Privacy

- No permissions at all, including no internet permission. No analytics,
  crash reporting, ads or accounts.
- Macros, OLE objects and ActiveX controls never run. The page refuses
  every request outside the app, so nothing a presentation links to is
  fetched.
- The app reads the file it is given and never writes to it.

### Limits

- Files up to 64 MB.
- Needs Android System WebView 88 or later. Find marks matches only from
  WebView 105; on older versions it moves to each match without marking it.
- Animations and slide transitions are not played.
- Some of the app's own messages have no desktop translation yet and stay
  in English.

### Measured

On the CI emulator (API 34, x86_64, no GPU), next to LeanDoc Android 0.4.0:
the first slide of a small file was drawn in a median of 1283 ms against
1472 ms for LeanDoc's first page, and in 2330 ms against 2580 ms in a
second run on a slower runner. A Google Play download is 757,004 bytes on
arm64-v8a. These are emulator numbers; start time on a real phone has not
been measured.
