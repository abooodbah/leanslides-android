# LeanSlides for Android

A small, read-only viewer for PowerPoint files on Android: `.pptx`, `.ppsx`,
`.potx` and the macro-enabled `.pptm`, `.ppsm` and `.potm`, whose macros are
never run. It works offline and has no network permission.

It is the Android version of desktop
[LeanSlides](https://github.com/abooodbah/leanslides) 0.3.1 and draws slides
with the same reader page and the same C++ core. It is not released yet; see
`PROGRESS.md` for where the work stands.

## What it does

- One slide at a time, fitted to the screen. Swipe or use the buttons in the
  bottom bar to move; pinch to zoom, double tap to fit again.
- Thumbnails in a Slides sheet that a round button opens, drawn only as they
  come into view.
- Present: full screen in landscape; tap or swipe to move on, back to stop.
- Speaker notes, Find in every slide and its notes, copy a slide's text.
- A presentation reopens on the slide you left it on.
- Open in another app, through Android's chooser.
- Five themes and the interface in English, Simplified Chinese, Japanese
  and Russian, set from a settings sheet that also shows the version.

The phone decisions are in `docs/SPEC.md`.

## Privacy

The app requests no permissions, including no network permission. Files are
read with the access the opening app grants and are never changed. Macros,
OLE objects and ActiveX controls never run, and the page refuses every
request outside the app, so nothing a presentation links to is fetched.

The app keeps the chosen theme and language, and the last slide you saw in
each presentation, on the phone only. A slide is kept as two hashes, a slide
number and a time, without the file's name and without anything from the
slides. The hashes are not a secret: someone who has a copy of a presentation
and can read the app's own files could check whether it was opened. "Forget
all reading positions" in the settings deletes them, and so does uninstalling
the app.

## Measured numbers

Release builds on the CI emulator (API 34, x86_64, WebView 113, no GPU),
next to LeanDoc Android 0.4.0 built from its tag, taking turns, with the
order flipped every round (`scripts/measure.sh`). These are emulator
numbers, not phone numbers. Two runs on the same app code, because the
runner itself moves the times a lot:
https://github.com/abooodbah/leanslides-android/actions/runs/50466606462 and
https://github.com/abooodbah/leanslides-android/actions/runs/50472310887

| Median | LeanSlides | LeanDoc Android 0.4.0 |
| --- | ---: | ---: |
| Cold start to first slide or page drawn, small file, ms | 2330 and 1283 | 2580 and 1472 |
| Same, 300-slide or 300-page file, ms | 2289 and 1605 | 4893 and 3152 |
| Total PSS after opening the large file, KB | 126,830 and 127,915 | 158,020 and 159,945 |
| Download from Google Play, arm64-v8a, bytes | 757,004 | 1,016,579 |
| Download from Google Play, armeabi-v7a, bytes | 573,978 | 826,945 |
| Download from Google Play, x86_64, bytes | 780,105 | 1,046,296 |

Each start time is the median of 18 cold starts per app (6 rounds of 3);
the large file and memory are the median of 4. The download sizes are the
split APKs `bundletool` makes from the bundle for one device (API 34, 420
dpi, English), added up. Jank is not shown: without a GPU both apps drop
most frames on this emulator, so the number says nothing about a phone.
Start time on a real phone has not been measured. Both apps report their
start through Android, which calls a page drawn somewhat before the picture
is on the screen.

## Building

You need JDK 17 or later, the Android SDK (platform 36) and NDK
28.2.13676358. Then:

```sh
./gradlew lint testDebugUnitTest assembleRelease bundleRelease
```

Instrumented tests need a running emulator or a connected device:

```sh
./gradlew connectedDebugAndroidTest
```

CI runs all of these on every pull request, with the instrumented tests on
API 26 and API 34 emulators, the desktop's core tests on the host, and the
measurements above.

## Signing for Google Play

A local release build without a key comes out unsigned. Google Play needs a
bundle signed with your own upload key. The key stays on your computer:
never commit it, and never put its password in this repository.
`.gitignore` already excludes `*.jks`, `*.keystore` and
`keystore.properties`.

1. Create the upload key once. `keytool` comes with the JDK:

   ```sh
   keytool -genkeypair -v -keystore ~/keys/leanslides-upload.jks \
     -alias upload -keyalg RSA -keysize 4096 -validity 10000
   ```

   Keep a backup of the file and its password somewhere safe.

2. Tell Gradle where it is. Create `keystore.properties` in the repository
   root (it is ignored by git):

   ```properties
   storeFile=/home/you/keys/leanslides-upload.jks
   storePassword=...
   keyAlias=upload
   keyPassword=...
   ```

3. Build the signed bundle:

   ```sh
   ./gradlew :app:bundleRelease
   ```

   The file is `app/build/outputs/bundle/release/app-release.aab`.

4. In Play Console, create the app, accept Play App Signing, and upload that
   bundle. Google keeps the app signing key; your key only proves uploads
   come from you.

## Store listing

`store/` holds what Play Console asks for: the short and full descriptions,
the data safety and content rating answers, the closed-test plan
(`store/closed-test.md`), the icon and feature graphic
(`tools/store-graphics/make.py`), and light, dark and right-to-left
screenshots taken on an emulator by the `screenshots` CI job
(`scripts/screenshots.sh`, fetched with `scripts/fetch-screenshots.sh`).
The screenshots show generated decks with invented names only.
`fastlane/metadata/android/en-US/` holds the same text and images for
fastlane. The site in `site/` is described in `site/README.md`.

## Licence

MIT. Third-party files keep their own licences; see
`THIRD_PARTY_NOTICES.md`.
