# Changelog

All notable changes to LeanSlides for Android. The project follows semantic
versioning. Each entry is also the text of that version's GitHub release,
in `docs/releases/`.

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
