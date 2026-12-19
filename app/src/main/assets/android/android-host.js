// The Android host's side of the reader page. It runs before the desktop's
// reader.js, which it does not change, and gives it what the Windows host's
// WebView2 gives:
//
// - window.chrome.webview, the bridge reader.js takes when it starts. The app
//   posts one message, "leanslides-port", with a MessagePort; messages go
//   both ways through that port. Posts made before it arrives wait for it.
// - The interface language. "System" in the reader follows
//   navigator.languages[0]; the app puts the language Android chose for it
//   from the phone's languages (?lang=en, zh-CN or ja) there, so the page
//   and the app agree. A language chosen in the settings comes in the host
//   message, as on the desktop.
// - Words the desktop does not have: "Open in another app" and the version
//   line in the settings; and the language that follows the phone is named
//   with the desktop's word for the system theme, not "Same as Windows".
// - The app's own failure messages: the reader knows the core's error codes;
//   for the app's codes (android-...) it shows the report's own message.
// - Swiping across the slide moves to the next or previous slide, as the
//   arrow keys do.
(function () {
  "use strict";

  var LANGUAGES = ["en", "zh-CN", "ja"];
  var wanted = new URLSearchParams(window.location.search).get("lang");
  if (LANGUAGES.indexOf(wanted) >= 0) {
    try {
      Object.defineProperty(navigator, "language", { get: function () { return wanted; } });
      Object.defineProperty(navigator, "languages", { get: function () { return [wanted]; } });
    } catch (_error) {
      // The page then follows the WebView's own language.
    }
  }

  // Words the desktop's tables lack. They are in English in every language
  // (the desktop has no translation for them), so they go in the English
  // table only, which the others fall back to.
  var ANDROID_STRINGS = {
    "editor.android": "Open in another app",
    "android.version": "Version {version}"
  };

  // "language.auto" says "Same as Windows" on the desktop. On a phone the
  // choice follows the phone, which the desktop's own word for the system
  // theme says in each language ("System", "跟随系统", "システム").
  function addStrings(api) {
    if (!api || !api.tables || !api.tables.en) return;
    Object.keys(api.tables).forEach(function (language) {
      var table = api.tables[language];
      Object.keys(ANDROID_STRINGS).forEach(function (key) {
        if (language === "en") table[key] = ANDROID_STRINGS[key];
        else delete table[key];
      });
      if (table["theme.system"]) table["language.auto"] = table["theme.system"];
    });
  }

  // i18n.js sets window.LeanSlidesStrings once; the strings are added at that
  // moment, before reader.js reads any of them.
  var strings = null;
  try {
    Object.defineProperty(window, "LeanSlidesStrings", {
      configurable: true,
      get: function () { return strings; },
      set: function (api) {
        addStrings(api);
        strings = api;
      }
    });
  } catch (_error) {
    // Without the setter the page shows the desktop's words.
  }

  var port = null;
  var waiting = [];
  var listeners = [];

  function deliver(data) {
    var event = { data: data };
    listeners.slice().forEach(function (listener) {
      try {
        listener(event);
      } catch (error) {
        console.error(error);
      }
    });
    afterDelivery(data);
  }

  window.addEventListener("message", function (event) {
    if (port || event.data !== "leanslides-port" || !event.ports || !event.ports[0]) return;
    port = event.ports[0];
    port.onmessage = function (message) { deliver(message.data); };
    waiting.splice(0).forEach(function (text) { port.postMessage(text); });
  });

  window.chrome = window.chrome || {};
  window.chrome.webview = Object.freeze({
    postMessage: function (text) {
      var value = String(text);
      if (port) port.postMessage(value);
      else waiting.push(value);
    },
    addEventListener: function (type, listener) {
      if (type === "message" && typeof listener === "function") listeners.push(listener);
    },
    removeEventListener: function (type, listener) {
      var at = listeners.indexOf(listener);
      if (type === "message" && at >= 0) listeners.splice(at, 1);
    }
  });

  function translate(key) {
    var strings = window.LeanSlidesStrings;
    var language = document.documentElement.lang || "en";
    return strings && strings.has(key) ? strings.translate(language, key) : "";
  }

  function afterDelivery(raw) {
    var data = raw;
    if (typeof raw === "string") {
      try {
        data = JSON.parse(raw);
      } catch (_error) {
        return;
      }
    }
    if (data && data.type === "host") showVersion(String(data.version || ""));
    if (!data || data.type !== "fallback" || !data.report) return;
    var code = String(data.report.errorCode || "");
    if (code.indexOf("android-") !== 0) return;
    // showState(kind, eyebrow, title, message): the eyebrow says what went
    // wrong, the title is the file name, the message says why.
    var eyebrow = document.getElementById("stateEyebrow");
    var message = document.getElementById("stateMessage");
    if (eyebrow) eyebrow.textContent = translate("state.errorTitle") || eyebrow.textContent;
    if (message) message.textContent = String(data.report.errorMessage || "");
  }

  // The app's version, at the foot of the settings panel. reader.js sets
  // every string again when the language changes, so this follows it.
  var version = "";

  function showVersion(value) {
    version = value;
    var panel = document.getElementById("settingsPanel");
    if (!panel || !version) return;
    var line = document.getElementById("androidVersion");
    if (!line) {
      line = document.createElement("p");
      line.id = "androidVersion";
      line.className = "settings-version";
      panel.appendChild(line);
    }
    line.textContent = window.LeanSlidesStrings
      ? window.LeanSlidesStrings.translate(document.documentElement.lang || "en", "android.version", { version: version })
      : version;
  }

  new MutationObserver(function () {
    var line = document.getElementById("androidVersion");
    if (line && version) {
      var text = window.LeanSlidesStrings.translate(document.documentElement.lang || "en", "android.version", { version: version });
      if (line.textContent !== text) line.textContent = text;
    }
  }).observe(document.documentElement, { attributes: true, attributeFilter: ["lang"] });

  // Swipes on the slide. A horizontal move of at least 48 px that is mostly
  // sideways turns the slide; anything else is left to the page (scrolling a
  // zoomed slide, selecting text, tapping a link).
  var SWIPE_PX = 48;
  var start = null;

  function key(name) {
    document.dispatchEvent(new KeyboardEvent("keydown", { key: name, bubbles: true, cancelable: true }));
  }

  function zoomedIn(stage) {
    return stage.dataset.zoom && stage.dataset.zoom !== "fit" &&
      (stage.scrollWidth > stage.clientWidth + 1 || stage.scrollHeight > stage.clientHeight + 1);
  }

  document.addEventListener("touchstart", function (event) {
    var stage = event.target.closest ? event.target.closest("#stage") : null;
    start = stage && event.touches.length === 1 && !zoomedIn(stage)
      ? { x: event.touches[0].clientX, y: event.touches[0].clientY }
      : null;
  }, { passive: true });

  document.addEventListener("touchend", function (event) {
    if (!start || event.changedTouches.length !== 1) return;
    var dx = event.changedTouches[0].clientX - start.x;
    var dy = event.changedTouches[0].clientY - start.y;
    start = null;
    if (Math.abs(dx) < SWIPE_PX || Math.abs(dx) < Math.abs(dy) * 1.5) return;
    var rtl = document.documentElement.dir === "rtl";
    key((dx < 0) !== rtl ? "ArrowRight" : "ArrowLeft");
  }, { passive: true });

  document.addEventListener("touchcancel", function () { start = null; }, { passive: true });

  window.LeanSlidesAndroid = Object.freeze({ connected: function () { return port !== null; } });
})();
