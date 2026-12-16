# LeanSlides for Android

A small, read-only viewer for PowerPoint files on Android: `.pptx`, `.ppsx`,
`.potx` and the macro-enabled `.pptm`, `.ppsm` and `.potm`, whose macros are
never run. It works offline and has no network permission.

It is the Android version of desktop
[LeanSlides](https://github.com/abooodbah/leanslides). Work in progress; see
`PROGRESS.md`.

## Build

    ./gradlew assembleDebug

Needs JDK 17 or later, the Android SDK (compile SDK 36) and NDK
28.2.13676358.

## Licence

MIT. Third-party files keep their own licences; see
`THIRD_PARTY_NOTICES.md`.
