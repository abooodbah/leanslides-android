# Data safety answers

Play Console > App content > Data safety. LeanSlides has no internet
permission and no third-party code that collects data, so every answer is
"no".

| Question | Answer |
| --- | --- |
| Does your app collect or share any of the required user data types? | No |
| Is all of the user data collected by your app encrypted in transit? | Not applicable: no data is collected or sent. |
| Do you provide a way for users to request that their data is deleted? | Not applicable: no data is collected. |

Why "no" is accurate:

- The manifest requests no permissions. With no internet permission the app
  cannot open network connections. CI checks the release APK for this on
  every pull request (`aapt2 dump permissions`).
- WebView's own usage metrics upload is turned off in the manifest
  (`android.webkit.WebView.MetricsOptOut`), and Safe Browsing lookups are
  off (`android.webkit.WebView.EnableSafeBrowsing`).
- No analytics, crash reporting, advertising or account libraries are
  included. The app has no AndroidX or other runtime libraries at all.
- The file a user opens is read in memory to show it and is not stored or
  sent anywhere. While Android keeps the screen's saved state, that state
  holds the open file's content:// address, so the file can be shown again
  after a restart of the app process. The app saves only the chosen theme,
  the chosen language, and the last slide seen in each of the last 1,000
  presentations, on the device, and turns off Android backup
  (`android:allowBackup="false"`). A slide is saved as two hashes, a slide
  number and a time, without the file's name or anything from the slides.
- Macros are never run in .pptm, .ppsm and .potm files, and OLE objects
  and ActiveX controls are never run in any file. Pictures, videos and
  backgrounds a presentation links to on the internet are never fetched;
  the page refuses every request outside the app (tested with the
  desktop's `network.pptm`).

Data deletion: "Forget all reading positions" in the settings deletes the
saved slides. Uninstalling removes them and the two saved settings.
