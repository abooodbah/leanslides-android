# LeanSlides for Android: what it does on a phone

LeanSlides for Android is a read-only viewer for PowerPoint files. It is the
Android version of desktop LeanSlides 0.4.0 and works like the other Android
Lean apps (LeanMark, LeanDoc, LeanRows). These are the decisions made before
the code. A change to one of them changes this file first.

## 1. Stack

- Kotlin, classic Views, the system WebView, and the desktop's C++ core built
  with the NDK for `arm64-v8a`, `armeabi-v7a` and `x86_64`. No Compose, no
  AndroidX at run time, no other libraries.
- The reader page is the desktop's `assets/` (`reader.html`, `reader.css`,
  `reader.js`, `render.js`, `geometry.js`, `i18n.js`, `presets.json` and the
  fonts), unchanged, plus two Android files: `android-host.js` (the bridge
  and the phone controls) and `android.css` (the phone layout).
- The core is the desktop's `src/core/`, unchanged. The JNI layer only moves
  bytes across.

## 2. What it opens

- `.pptx`, `.ppsx`, `.potx`, `.pptm`, `.ppsm` and `.potm`. Macros, OLE
  objects and ActiveX controls are never run; the core never loads them.
- Intent filters for the six MIME types, the macro types both as registered
  (`macroEnabled`) and in lower case, because filters compare types exactly.
- `application/octet-stream` and `application/zip` are matched by the six
  extensions, as LeanDoc Android does for its types. The Open button's picker
  offers the six types, `.ppt`, `.odp` and generic binary data.
- The core decides by content what a file is, never by its name. A
  presentation with a wrong name opens; a Word file named `.pptx` gets the
  desktop's "not a presentation" message.
- A legacy `.ppt`, an `.odp`, an encrypted file, a damaged file or a file over
  the size limit gets the desktop's plain message on the reader page, not a
  crash.
- Size limit: 64 MB, as LeanDoc Android. The core keeps the file's bytes for
  the life of the deck, in one app heap. The desktop's limit is 512 MiB; its
  message names that number, so the app sends its own code and an
  Android-only sentence.

## 3. Host contract

The app answers the same addresses as the desktop's Windows host
(`docs/HOST.md`, `src/windows/DeckUrl.h`):

- The page and its files come from `https://app.leanslides.invalid/`, answered
  in `shouldInterceptRequest`. Nothing comes from disk or the network.
- `/deck/<tab>/<generation>/index.json`, `details.json`, `slide/<n>.json`
  and `media?id=<id>`. One deck is open at a time. The
  generation grows with every file opened. The tab is the generation the file
  was first opened with, and stays when the same file is read again, because
  the reader keeps the slide and zoom of each tab number it has seen. An address for an older
  generation, a slide past the end, or a picture no built slide names gets
  404, as on the desktop. Every other request, local or remote, is refused.
- Pictures only as PNG, JPEG, GIF or BMP, after the core has checked their
  signature (`IsServableMediaType`).
- Messages: the page posts the desktop's messages (`ready`, `rendered`,
  `renderFailed`, `open`, `openInEditor`, `link`, `setTheme`,
  `setLanguage`, `present`, `reload`, `clearPlaces`); tab and recent-file messages are
  ignored. The app sends `host`, `theme`, `empty`, `status`, `document`,
  `fallback`, `presenting` and `placesCleared`. The page asks for its
  message port (`/android-connect`) while it is still loading, and is told in
  its address when a file is on its way (`opening=1`), so that the slide is
  the first thing it draws. When the file takes long, the page with its Open
  button is shown: 700 ms after the page started, or 400 ms after it said
  `ready`, whichever is later.
- Links go to another app only after the core's `NormalizeExternalLink`
  accepts them (http, https with a host, mailto), after the page's own
  confirmation dialog, through Android's chooser.

## 4. On a phone

- **One slide at a time**, fitted to the screen width. Swipe left or right,
  or the previous and next buttons in the bottom bar, to move. Pinch to zoom; a
  double tap fits the slide again. While zoomed, a swipe moves the slide
  instead of changing it. Rotation keeps the current slide (the activity
  handles the change itself; the page stays).
- **Thumbnails** in the Slides sheet, a bottom sheet that the round button
  above the bottom bar opens, as two columns. They are drawn only as they come
  into view and dropped when far away, by the desktop's own code, and none is
  drawn or placed in the page before the sheet is first opened. Tap one to go
  to it.
- **Present**: full screen in landscape with the system bars hidden. A tap or
  a swipe moves on; back ends it and the phone returns to how it was. Slides
  hidden in the show are passed over, as on the desktop.
- **Speaker notes** under the slide, shown or hidden with the Notes button in
  the second row of the top bar.
- **Find** in every slide and its notes, with next and previous match
  buttons, using the desktop's search over `details.json`.
- **Copy** the slide's text with the Copy button in the second row.
- **Open in another app** hands the file to another viewer or editor through
  the system chooser, with a read grant, never to LeanSlides itself.
- There is no menu. The first row of the top bar holds the file name, the
  theme dot, Settings, Open in another app and Open; the second holds Find
  and the Notes, Copy and Present icon buttons. Each button drives the
  desktop's own button or keyboard shortcut, so the reader code stays the
  desktop's. The bottom bar is one row: previous, the slide position, next.
- **Settings** is a bottom sheet: the five themes (System, Light, Dark, Dim, Dusk), the
  Language choice (System, English, 简体中文, 日本語, Русский), "Forget all reading
  positions" and the app's version.
  The desktop's keyboard shortcut list is hidden on a phone.
- **Empty and error screens** are the reader page's own state pane under the
  same two-row top bar, as in LeanDoc Android. The page starts when the app
  starts, with or without a file, so the first launch without a file starts a
  WebView too. A phone whose WebView is older than 88 shows a plain message
  instead.
- Back closes an open sheet or dialog first, then ends a show, then leaves
  the app.

Skipped, as LeanDoc Android skips them: tabs, keyboard shortcuts as a
documented feature (a hardware keyboard still works, as on the desktop),
drag and drop, and the recent-files list (LeanDoc Android has none; the page
gets an empty list).

## 5. Languages and themes

- English, Simplified Chinese (`values-zh-rCN`; `zh-SG` and `zh-Hans` fall
  back to it), Japanese (`values-ja`) and Russian (`values-ru`). The words are
  desktop LeanSlides's (`assets/i18n.js`), except that the note on reading
  positions says "phone" where the desktop's says "computer", and that the
  Russian for the language "System" agrees with "language", not with "theme"
  (`android-host.js`). Strings only the
  Android app has stay in English and are listed in each pull request.
- "System" follows the language Android picks for the app, not the page's
  first browser language, so the app's own strings and the page agree (a
  phone set to French then Japanese shows Japanese in both).
- Themes and their colours are the desktop's; the window and system bars take
  the reader's surface colour.

## 6. Safety and privacy

- No `INTERNET` permission, no storage permission, no analytics, crash
  reporting or ads. The app reads a file with the grant of the intent that
  brought it and never writes to it. It keeps the theme, the language and the
  reading positions (section 9), and nothing else.
- WebView: JavaScript on for the app's own page only; no file or content
  access; no DOM storage; Safe Browsing and metrics off; no new windows.
- Every request the page makes outside the app's own origin is refused.
  `network.pptm` (generated by the desktop's script) proves that its linked
  picture, picture fill, external picture, video, OLE object, background and
  hyperlinks fetch nothing and show labelled boxes.

## 7. Staying lean

- Only what is on screen is built: the current slide, its two neighbours
  fetched ahead, and the thumbnails in view, as on the desktop.
- Aims, measured on the CI emulator against LeanDoc Android 0.4.0 with a
  document of similar size: start no slower, and an APK of at most 5 MB per
  ABI.
- The oldest WebView supported is 88. The desktop page uses CSS `inset`
  (87) and `:where` (88) and `Element.replaceChildren` (86). An older
  WebView gets a plain message asking for an update, as in LeanDoc Android.

## 8. Proof

- The core built for Android writes byte-identical index, details and slide
  JSON to the desktop core it was copied from for every committed fixture. CI runs it
  on the x86_64 emulator; arm64 needs a real phone (the core is compiled with
  `-ffp-contract=off` so arm64 does not fuse multiply and add where x86_64
  does not).
- The desktop's core, model and host logic tests run on the shipped copy of
  the core on the CI host, with a large set of damaged files.

## 9. Reading positions

A presentation reopens on the slide it was last left on. The rules are the
desktop's (`docs/HOST.md`, "Reading positions", and `core/Places.h`):

- Kept per presentation: a hash of the file's list of parts with their sizes
  and checksums, a hash of its name with its creation date and author, the
  slide's number, and the time. The file's address (`content://`) is not
  used: another app gives the same file another address the next time, and
  the app asks for no lasting access to it.
- The place with the same content wins, else the newest with the same name
  hash, which is an edited file. An edited file opens on the same slide
  number; slides added or removed before it are not followed. A place past
  the end opens the last slide.
- A presentation that never left its first slide is not recorded. At most
  1,000 are kept and the oldest goes first.

On the phone:

- The text is in `places.txt` in the app's no-backup folder, written to a new
  file that then takes the old one's place (`AtomicFile`). It is written
  400 ms after a slide change and in `onPause`, the last moment Android
  promises before it ends an app.
- A missing, damaged or unwritable file never stops a presentation from
  opening.
- A file read again while it is open, a rotation, and a new page after the
  WebView's own process ended all keep the slide on screen.
- Present is not changed: the Present button starts at the first shown slide,
  as before. The place follows the slide on screen, also during a show, so
  after a show it is the slide the show ended on.
- "Forget all reading positions" in the settings deletes the file. The slide
  on screen is recorded again only once another slide is shown.
- The page is given the place with the presentation and draws that slide
  first. Slide 1 is not drawn before it.
