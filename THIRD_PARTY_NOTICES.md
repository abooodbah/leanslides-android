# Third-party notices

LeanSlides for Android is MIT licensed (see `LICENSE`). It uses the following
third-party files. Each keeps its own licence.

| Component | Where | Licence |
| --- | --- | --- |
| Gradle wrapper | `gradlew`, `gradlew.bat`, `gradle/wrapper/` | Apache License 2.0 |
| miniz 3.1.2 (https://github.com/richgel999/miniz) | `app/src/main/cpp/third_party/miniz/`, compiled into `libleanslides.so` | MIT, `app/src/main/cpp/third_party/miniz/LICENSE` |
| pugixml 1.16 (https://github.com/zeux/pugixml) | `app/src/main/cpp/third_party/pugixml/`, compiled into `libleanslides.so` | MIT, `app/src/main/cpp/third_party/pugixml/LICENSE.md` |
| LeanSlides desktop core v0.2.0 | `app/src/main/cpp/core/`, `native-tests/desktop/`, `fixtures/desktop/` | MIT, same author |

miniz and pugixml come through desktop LeanSlides v0.2.0, unchanged, with
their README files saying where each release came from. Those README files
still name the desktop's sister app, where they were first added.

The reader page arrives in the next step and is listed here when it does.
