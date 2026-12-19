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

  // Touch on the slide. A horizontal move of at least 48 px that is mostly
  // sideways turns the slide; anything else is left to the page (scrolling a
  // zoomed slide, selecting text, tapping a link). Two fingers zoom in and
  // out with the reader's own zoom steps; a double tap fits the slide again.
  var SWIPE_PX = 48;
  var PINCH_STEP = 1.25;
  var DOUBLE_TAP_MS = 300;
  var start = null;
  var pinch = null;
  var lastTap = null;

  function key(name, options) {
    var init = { key: name, bubbles: true, cancelable: true };
    Object.keys(options || {}).forEach(function (option) { init[option] = options[option]; });
    document.dispatchEvent(new KeyboardEvent("keydown", init));
  }

  function zoomedIn(stage) {
    return stage.dataset.zoom && stage.dataset.zoom !== "fit" &&
      (stage.scrollWidth > stage.clientWidth + 1 || stage.scrollHeight > stage.clientHeight + 1);
  }

  function distance(touches) {
    return Math.hypot(touches[0].clientX - touches[1].clientX, touches[0].clientY - touches[1].clientY);
  }

  function presenting() {
    return document.documentElement.hasAttribute("data-presenting");
  }

  document.addEventListener("touchstart", function (event) {
    var stage = event.target.closest ? event.target.closest("#stage") : null;
    if (stage && event.touches.length === 2 && !presenting()) {
      pinch = { distance: distance(event.touches) };
      start = null;
      return;
    }
    if (!stage || event.touches.length !== 1) {
      start = null;
      return;
    }
    // A zoomed slide scrolls under the finger instead of turning.
    start = { x: event.touches[0].clientX, y: event.touches[0].clientY, stage: stage, swipe: !zoomedIn(stage) };
  }, { passive: true });

  document.addEventListener("touchmove", function (event) {
    if (!pinch || event.touches.length !== 2) return;
    var now = distance(event.touches);
    if (now >= pinch.distance * PINCH_STEP) {
      document.getElementById("zoomIn").click();
      pinch.distance = now;
    } else if (now <= pinch.distance / PINCH_STEP) {
      document.getElementById("zoomOut").click();
      pinch.distance = now;
    }
  }, { passive: true });

  document.addEventListener("touchend", function (event) {
    if (pinch) {
      if (event.touches.length < 2) pinch = null;
      lastTap = null;
      return;
    }
    if (!start || event.changedTouches.length !== 1) return;
    var begun = start;
    start = null;
    var dx = event.changedTouches[0].clientX - begun.x;
    var dy = event.changedTouches[0].clientY - begun.y;
    if (Math.abs(dx) < 10 && Math.abs(dy) < 10) {
      // A tap. Two in a row fit a zoomed slide again (Ctrl+0 on the desktop).
      var now = Date.now();
      if (lastTap && now - lastTap.time < DOUBLE_TAP_MS && !presenting() &&
          Math.abs(begun.x - lastTap.x) < 40 && Math.abs(begun.y - lastTap.y) < 40) {
        lastTap = null;
        if (begun.stage.dataset.zoom && begun.stage.dataset.zoom !== "fit") key("0", { ctrlKey: true });
      } else {
        lastTap = { time: now, x: begun.x, y: begun.y };
      }
      return;
    }
    lastTap = null;
    if (!begun.swipe) return;
    if (Math.abs(dx) < SWIPE_PX || Math.abs(dx) < Math.abs(dy) * 1.5) return;
    var rtl = document.documentElement.dir === "rtl";
    key((dx < 0) !== rtl ? "ArrowRight" : "ArrowLeft");
  }, { passive: true });

  document.addEventListener("touchcancel", function () {
    start = null;
    pinch = null;
  }, { passive: true });

  // ------------------------------------------------------ phone controls
  //
  // Each control drives the desktop's own button or keyboard shortcut, so
  // the reader's behaviour stays the desktop's. Labels are the desktop's
  // words for the same actions.

  function t(key, values) {
    var api = window.LeanSlidesStrings;
    return api ? api.translate(document.documentElement.lang || "en", key, values) : key;
  }

  function el(tag, attributes, children) {
    var node = document.createElement(tag);
    Object.keys(attributes || {}).forEach(function (name) { node.setAttribute(name, attributes[name]); });
    (children || []).forEach(function (child) { node.appendChild(child); });
    return node;
  }

  function icon(path) {
    var svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    svg.setAttribute("viewBox", "0 0 16 16");
    svg.setAttribute("aria-hidden", "true");
    var shape = document.createElementNS("http://www.w3.org/2000/svg", "path");
    shape.setAttribute("d", path);
    svg.appendChild(shape);
    return svg;
  }

  function byId(id) { return document.getElementById(id); }

  // The desktop's shortcut for an action, sent to the page as a key press.
  function press(name, options) {
    var init = { key: name, bubbles: true, cancelable: true };
    Object.keys(options || {}).forEach(function (option) { init[option] = options[option]; });
    (options && options.target ? options.target : document).dispatchEvent(new KeyboardEvent("keydown", init));
  }

  var MENU = [
    { action: "notes", label: function () { return t("notes.button"); }, run: function () { byId("notesButton").click(); } },
    { action: "present", label: function () { return t("present.button"); }, run: function () { byId("presentButton").click(); } },
    { action: "copy", label: function () { return t("shortcut.copy"); },
      run: function () { press("C", { ctrlKey: true, shiftKey: true }); } },
    { action: "editor", label: function () { return t("editor.android"); }, run: function () { byId("editorButton").click(); } },
    { action: "open", label: function () { return t("open.button"); }, run: function () { byId("openButton").click(); } },
    { action: "settings", label: function () { return t("settings.title"); }, run: function () { byId("settingsButton").click(); } }
  ];
  var DOCUMENT_ACTIONS = ["notes", "present", "copy", "editor"];

  var menuButton = null;
  var menu = null;

  function closeMenu() {
    if (!menu || menu.hidden) return false;
    menu.hidden = true;
    menuButton.setAttribute("aria-expanded", "false");
    return true;
  }

  function openMenu() {
    var hasDocument = document.documentElement.hasAttribute("data-has-document");
    Array.prototype.forEach.call(menu.children, function (item) {
      var action = item.dataset.action;
      item.hidden = (DOCUMENT_ACTIONS.indexOf(action) >= 0 && !hasDocument) ||
        (action === "editor" && byId("editorButton").hidden);
    });
    // Under the button, at the right edge.
    menu.style.top = Math.round(menuButton.getBoundingClientRect().bottom + 4) + "px";
    menu.hidden = false;
    menuButton.setAttribute("aria-expanded", "true");
  }

  function label() {
    if (!menuButton) return;
    menuButton.setAttribute("aria-label", t("toolbar.label"));
    menuButton.title = t("toolbar.label");
    Array.prototype.forEach.call(menu.children, function (item, index) { item.textContent = MENU[index].label(); });
    byId("androidPrevious").setAttribute("aria-label", t("shortcut.previousSlide"));
    byId("androidNext").setAttribute("aria-label", t("shortcut.nextSlide"));
    byId("androidFindPrevious").setAttribute("aria-label", t("shortcut.previousMatch"));
    byId("androidFindNext").setAttribute("aria-label", t("shortcut.nextMatch"));
  }

  function addControls() {
    var toolbar = document.querySelector(".toolbar");
    var settings = byId("settingsButton");
    if (!toolbar || !settings) return;

    // The menu: on a phone the toolbar's buttons move into it (android.css).
    menuButton = el("button", { id: "androidMenuButton", class: "button button-ghost button-icon", type: "button",
      "aria-haspopup": "menu", "aria-expanded": "false", "aria-controls": "androidMenu" },
      [icon("M7.4 3.5h1.2M7.4 8h1.2M7.4 12.5h1.2")]);
    menu = el("div", { id: "androidMenu", class: "android-menu", role: "menu" });
    menu.hidden = true;
    MENU.forEach(function (entry) {
      var item = el("button", { type: "button", role: "menuitem", "data-action": entry.action });
      item.addEventListener("click", function () {
        closeMenu();
        entry.run();
      });
      menu.appendChild(item);
    });
    toolbar.appendChild(menuButton);
    document.body.appendChild(menu);
    menuButton.addEventListener("click", function () {
      if (menu.hidden) openMenu();
      else closeMenu();
    });
    document.addEventListener("pointerdown", function (event) {
      if (!menu.hidden && !menu.contains(event.target) && !menuButton.contains(event.target)) closeMenu();
    }, true);
    menu.addEventListener("keydown", function (event) {
      if (event.key === "Escape") {
        event.preventDefault();
        closeMenu();
        menuButton.focus();
      }
    });

    // Previous and next slide, beside the slide counter.
    var counter = byId("slideCounter");
    var previous = el("button", { id: "androidPrevious", class: "android-step", type: "button" }, [icon("M10 3L5 8l5 5")]);
    var next = el("button", { id: "androidNext", class: "android-step", type: "button" }, [icon("M6 3l5 5-5 5")]);
    previous.addEventListener("click", function () { press("PageUp"); });
    next.addEventListener("click", function () { press("PageDown"); });
    counter.parentNode.insertBefore(previous, counter);
    counter.parentNode.appendChild(next);

    // Previous and next match, in the find field.
    var find = byId("findInput");
    var findPrevious = el("button", { id: "androidFindPrevious", class: "android-match", type: "button" }, [icon("M4 10l4-4 4 4")]);
    var findNext = el("button", { id: "androidFindNext", class: "android-match", type: "button" }, [icon("M4 6l4 4 4-4")]);
    // pointerdown would move the focus away from the field and close the
    // keyboard; the buttons keep it where it is.
    [findPrevious, findNext].forEach(function (button) {
      button.addEventListener("pointerdown", function (event) { event.preventDefault(); });
    });
    findPrevious.addEventListener("click", function () { press("Enter", { shiftKey: true, target: find }); });
    findNext.addEventListener("click", function () { press("Enter", { target: find }); });
    find.parentNode.appendChild(findPrevious);
    find.parentNode.appendChild(findNext);

    label();
    new MutationObserver(label).observe(document.documentElement, { attributes: true, attributeFilter: ["lang"] });
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", addControls);
  else addControls();

  // ------------------------------------------------------ back

  // Back closes what is open, in the order a person would expect, and says
  // whether it did; when nothing is open the app leaves.
  function back() {
    var dialog = byId("linkDialog");
    if (dialog && !dialog.hidden) {
      byId("linkCancel").click();
      return true;
    }
    if (closeMenu()) return true;
    var settings = byId("settingsPanel");
    if (settings && !settings.hidden) {
      byId("settingsClose").click();
      return true;
    }
    if (document.documentElement.hasAttribute("data-presenting")) {
      press("Escape");
      return true;
    }
    return false;
  }

  // The app takes back only while something is open, so that otherwise
  // Android's own back (and its preview of leaving) applies. It is told
  // whenever that changes.
  var backOpen = false;

  function somethingOpen() {
    var dialog = byId("linkDialog");
    var settings = byId("settingsPanel");
    return !!((dialog && !dialog.hidden) || (menu && !menu.hidden) || (settings && !settings.hidden) ||
      document.documentElement.hasAttribute("data-presenting"));
  }

  function reportBack() {
    var open = somethingOpen();
    if (open === backOpen) return;
    backOpen = open;
    window.chrome.webview.postMessage(JSON.stringify({ type: "androidBack", open: open }));
  }

  function watchBack() {
    var observer = new MutationObserver(reportBack);
    observer.observe(document.documentElement, { attributes: true, attributeFilter: ["data-presenting"] });
    ["linkDialog", "settingsPanel", "androidMenu"].forEach(function (id) {
      var node = byId(id);
      if (node) observer.observe(node, { attributes: true, attributeFilter: ["hidden"] });
    });
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", watchBack);
  else watchBack();

  window.LeanSlidesAndroid = Object.freeze({
    connected: function () { return port !== null; },
    back: back
  });
})();
