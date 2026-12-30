# Third-party notices

LeanSlides for Android is MIT licensed (see `LICENSE`). It uses the following
third-party files. Each keeps its own licence.

| Component | Where | Licence |
| --- | --- | --- |
| Gradle wrapper | `gradlew`, `gradlew.bat`, `gradle/wrapper/` | Apache License 2.0 |
| miniz 3.1.2 (https://github.com/richgel999/miniz) | `app/src/main/cpp/third_party/miniz/`, compiled into `libleanslides.so` | MIT, `app/src/main/cpp/third_party/miniz/LICENSE` |
| pugixml 1.16 (https://github.com/zeux/pugixml) | `app/src/main/cpp/third_party/pugixml/`, compiled into `libleanslides.so` | MIT, `app/src/main/cpp/third_party/pugixml/LICENSE.md` |
| LeanSlides desktop core and reader page, commit 130f73f after v0.3.1 | `app/src/main/cpp/core/`, `app/src/main/cpp/windows/DeckUrl.h`, `app/src/main/assets/reader/`, `native-tests/desktop/`, `fixtures/desktop/` | MIT, same author |
| IBM Plex Sans and IBM Plex Serif (https://github.com/IBM/plex), from @fontsource 5.3.0 | `app/src/main/assets/reader/fonts/` | SIL Open Font License 1.1 |
| ECMA-376 preset shape definitions, from Apache POI commit 4793c3e | converted to `app/src/main/assets/reader/presets.json` | ECMA-376 (no restriction); Apache License 2.0 for the POI copy |

miniz and pugixml come through desktop LeanSlides, unchanged, with
their README files saying where each release came from. Those README files
still name the desktop's sister app, where they were first added.

The reader page, its fonts and `presets.json` come through desktop
LeanSlides, unchanged. The desktop's own notices file, with the full licence texts
(including the SIL Open Font License and Apache POI's NOTICE), is copied
unchanged to `third_party/desktop/THIRD_PARTY_NOTICES.md`. It also lists the
WebView2 SDK and a website font, which this app does not ship.
