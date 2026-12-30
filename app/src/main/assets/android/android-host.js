// The Android host's side of the reader page. It runs before the desktop's
// reader.js, which it does not change, and gives it what the Windows host's
// WebView2 gives:
//
// - window.chrome.webview, the bridge reader.js takes when it starts. The app
//   posts one message, "leanslides-port", with a MessagePort; messages go
//   both ways through that port. Posts made before it arrives wait for it.
// - The interface language. "System" in the reader follows
//   navigator.languages[0]; the app puts the language Android chose for it
//   from the phone's languages (?lang=en, zh-CN, ja or ru) there, so the page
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

  var LANGUAGES = ["en", "zh-CN", "ja", "ru"];
  var parameters = new URLSearchParams(window.location.search);
  var wanted = parameters.get("lang");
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
  // theme says in each language ("System", "跟随系统", "システム"). In Russian
  // that word agrees with "theme", so the language has a word of its own.
  function addStrings(api) {
    if (!api || !api.tables || !api.tables.en) return;
    Object.keys(api.tables).forEach(function (language) {
      var table = api.tables[language];
      Object.keys(ANDROID_STRINGS).forEach(function (key) {
        if (language === "en") table[key] = ANDROID_STRINGS[key];
        else delete table[key];
      });
      if (table["theme.system"]) table["language.auto"] = language === "ru" ? "Системный" : table["theme.system"];
      var words = PHONE_WORDS[language];
      if (words && table["places.note"]) table["places.note"] = table["places.note"].replace(words[0], words[1]);
    });
  }

  // The desktop's note on reading positions names the computer.
  var PHONE_WORDS = {
    "en": ["on this computer only", "on this phone only"],
    "zh-CN": ["只保存在这台电脑上", "只保存在这部手机上"],
    "ja": ["このコンピューターだけ", "このスマートフォンだけ"],
    "ru": ["только на этом компьютере", "только на этом телефоне"]
  };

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

  // With a file on its way the page draws nothing until the file is there,
  // or until OPENING_MS have passed. Drawing the empty screen first made
  // every start draw the page twice, and the second picture, the slide, had
  // to wait for the first.
  var OPENING_MS = 700;

  function endOpening() {
    if (document.documentElement.hasAttribute("data-opening")) document.documentElement.removeAttribute("data-opening");
  }

  if (parameters.get("opening") === "1") {
    document.documentElement.setAttribute("data-opening", "");
    window.setTimeout(endOpening, OPENING_MS);
    var opening = new MutationObserver(function () {
      if (/^(ready|failed|fallback)$/.test(document.documentElement.dataset.renderState || "")) {
        opening.disconnect();
        endOpening();
      }
    });
    opening.observe(document.documentElement, { attributes: true, attributeFilter: ["data-render-state"] });
  }

  var port = null;
  var waiting = [];
  var posted = [];
  var listeners = [];

  function deliver(data) {
    beginControls();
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
    if (event.data !== "leanslides-port" || !event.ports || !event.ports[0]) return;
    // The app sends another port only when it has heard nothing on the last
    // one, so what was posted there is posted again.
    port = event.ports[0];
    port.onmessage = function (message) {
      posted = null;
      deliver(message.data);
    };
    if (posted) posted = posted.concat(waiting.splice(0));
    (posted || waiting.splice(0)).forEach(function (text) { port.postMessage(text); });
  });
  // Asks for the port now, not when the whole page has loaded.
  fetch("/android-connect").catch(function () {});

  window.chrome = window.chrome || {};
  window.chrome.webview = Object.freeze({
    postMessage: function (text) {
      var value = String(text);
      if (!port) {
        waiting.push(value);
        return;
      }
      if (posted) posted.push(value);
      port.postMessage(value);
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
  //
  // On a phone (pages up to 760 px wide) the toolbar is two rows, as in
  // the document reader. The theme, settings, other-app and Open buttons move up beside
  // the file name; Find, Notes, Copy and Present share the second row
  // (android.css). The slide thumbnails are not a strip: the round button at
  // the bottom right opens them in a sheet, as LeanMark and the document reader open
  // their contents. The pane itself moves into the sheet, so the reader's
  // own code still draws each thumbnail only as it comes into view.

  var SVG = "http://www.w3.org/2000/svg";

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
    var svg = document.createElementNS(SVG, "svg");
    svg.setAttribute("viewBox", "0 0 16 16");
    svg.setAttribute("aria-hidden", "true");
    var shape = document.createElementNS(SVG, "path");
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

  function afterNextFrame(callback) {
    window.requestAnimationFrame(function () { window.requestAnimationFrame(callback); });
  }

  var phone = window.matchMedia ? window.matchMedia("(max-width: 760px)") : { matches: false };

  // The sheet that is open, if any, and the button that opened it.
  var sheet = null;
  var returnFocus = null;
  var slidesButton = null;
  var copyButton = null;

  function closeSheet(restoreFocus) {
    if (!sheet) return false;
    var closing = sheet;
    sheet = null;
    closing.element.hidden = true;
    closing.scrim.hidden = true;
    closing.button.setAttribute("aria-expanded", "false");
    delete document.documentElement.dataset.sheet;
    var target = returnFocus;
    returnFocus = null;
    if (restoreFocus && target && target.isConnected) target.focus({ preventScroll: true });
    reportBack();
    return true;
  }

  function openSheet(opening) {
    if (sheet === opening) return;
    closeSheet(false);
    sheet = opening;
    returnFocus = opening.button;
    opening.attach();
    opening.element.hidden = false;
    opening.scrim.hidden = false;
    opening.button.setAttribute("aria-expanded", "true");
    document.documentElement.dataset.sheet = opening.name;
    reportBack();
    opening.opened();
  }

  function makeSheet(name, button, opened) {
    var scrim = el("div", { class: "android-scrim" });
    scrim.hidden = true;
    var element = el("section", { class: "android-sheet", id: name + "Sheet", role: "dialog", "aria-modal": "true",
      "aria-labelledby": name + "SheetTitle" });
    element.hidden = true;
    var heading = el("h2", { id: name + "SheetTitle" });
    var close = el("button", { type: "button", class: "android-sheet-close" }, [icon("M4 4l8 8M12 4l-8 8")]);
    element.appendChild(el("div", { class: "android-sheet-head" }, [heading, close]));
    // The sheet is added to the page when it is first opened (attach): with
    // it, and the thumbnail pane in it, in the page from the start, the first
    // slide was drawn up to about 3 s later in a third of the starts on the
    // emulator.
    var made = { name: name, element: element, scrim: scrim, heading: heading, close: close, button: button, opened: opened,
      attach: function () {
        if (element.parentNode) return;
        document.body.appendChild(scrim);
        document.body.appendChild(element);
      } };
    scrim.addEventListener("click", function () { closeSheet(true); });
    close.addEventListener("click", function () { closeSheet(true); });
    button.setAttribute("aria-haspopup", "dialog");
    button.setAttribute("aria-expanded", "false");
    button.setAttribute("aria-controls", element.id);
    button.addEventListener("click", function () {
      if (sheet === made) closeSheet(true);
      else openSheet(made);
    });
    return made;
  }

  // Two columns of thumbnails. The reader draws each at a fixed 168 px, so
  // the sheet scales them (CSS zoom) to the room the two columns have.
  var THUMB_WIDTH = 168;

  function fitThumbs() {
    var list = byId("thumbList");
    if (!list) return;
    var width = list.clientWidth;
    if (!width) return;
    var style = window.getComputedStyle(list);
    var gap = parseFloat(style.columnGap) || 0;
    var inner = width - parseFloat(style.paddingLeft) - parseFloat(style.paddingRight);
    var column = (inner - gap) / 2 - 8;
    list.style.setProperty("--thumb-zoom", String(Math.max(0.5, Math.min(1.3, column / THUMB_WIDTH))));
  }

  // The current slide in the middle of the sheet's list.
  function showCurrentThumb() {
    var thumbs = byId("thumbs");
    var current = byId("thumbList") && byId("thumbList").querySelector("[aria-current='true']");
    if (!thumbs || !current) return null;
    var top = current.getBoundingClientRect().top - thumbs.getBoundingClientRect().top + thumbs.scrollTop;
    thumbs.scrollTop = Math.max(0, top - (thumbs.clientHeight - current.offsetHeight) / 2);
    return current;
  }

  function setUpSlidesSheet(statusBar) {
    var thumbs = byId("thumbs");
    var list = byId("thumbList");
    var pane = byId("readerPane");
    if (!thumbs || !list || !pane || !statusBar) return null;
    slidesButton = el("button", { id: "slidesButton", class: "android-fab", type: "button" },
      [icon("M2 4h12M2 8h12M2 12h8")]);
    statusBar.appendChild(slidesButton);
    var made = makeSheet("slides", slidesButton, function () {
      fitThumbs();
      var current = showCurrentThumb();
      var first = current ? current.firstElementChild : made.close;
      first.focus({ preventScroll: true });
    });
    function update() {
      slidesButton.hidden = !list.childElementCount;
      if (slidesButton.hidden && sheet === made) closeSheet(false);
    }
    new MutationObserver(update).observe(list, { childList: true });
    update();
    // A tapped thumbnail: the reader's own handler has gone to the slide
    // (it was registered first); the sheet gives way to it.
    list.addEventListener("click", function (event) {
      if (sheet === made && event.target.closest && event.target.closest(".thumb")) closeSheet(false);
    });
    var home = pane;
    function place() {
      if (phone.matches) {
        if (thumbs.parentNode !== made.element) made.element.appendChild(thumbs);
      } else {
        if (sheet === made) closeSheet(false);
        if (thumbs.parentNode !== home) home.insertBefore(thumbs, home.firstChild);
      }
    }
    place();
    return { place: place, sheet: made };
  }

  // The label of each control, in the page's language; again after every
  // change of language.
  function label() {
    if (!slidesButton || !slidesSheet) return;
    var slides = t("thumbs.label");
    slidesButton.setAttribute("aria-label", slides);
    slidesButton.title = slides;
    slidesSheet.heading.textContent = slides;
    slidesSheet.close.setAttribute("aria-label", t("close.escTitle"));
    slidesSheet.close.title = t("close.escTitle");
    copyButton.setAttribute("aria-label", t("shortcut.copy"));
    copyButton.title = t("shortcut.copy");
    [["androidPrevious", "shortcut.previousSlide"], ["androidNext", "shortcut.nextSlide"]].forEach(function (pair) {
      var button = byId(pair[0]);
      var name = t(pair[1]);
      button.setAttribute("aria-label", name);
      if (button.textContent !== name) button.textContent = name;
    });
    var settingsName = t("settings.title");
    var gear = byId("settingsButton");
    if (gear && gear.getAttribute("aria-label") !== settingsName) {
      gear.setAttribute("aria-label", settingsName);
      gear.title = settingsName;
    }
    byId("androidFindPrevious").setAttribute("aria-label", t("shortcut.previousMatch"));
    byId("androidFindNext").setAttribute("aria-label", t("shortcut.nextMatch"));
  }

  var slidesSheet = null;

  // A slide taller than wide fitted on the stage can reach the round button;
  // the stage then keeps the button's room clear (android.css).
  function watchSlideShape() {
    var stage = byId("stage");
    if (!stage) return;
    var root = document.documentElement;
    function check() {
      var frame = stage.firstElementChild;
      var tall = !!(frame && frame.dataset.width && Number(frame.dataset.height) > Number(frame.dataset.width));
      if (tall === root.hasAttribute("data-tall-slide")) return;
      root.toggleAttribute("data-tall-slide", tall);
      refit();
    }
    // The reader fits the slide to the stage's height when it hears a
    // resize; the stage's height changes with the margin, so say it again
    // once the new height has settled.
    function refit() {
      window.dispatchEvent(new Event("resize"));
      window.requestAnimationFrame(function () {
        window.requestAnimationFrame(function () { window.dispatchEvent(new Event("resize")); });
      });
    }
    var height = stage.clientHeight;
    if (window.ResizeObserver) {
      new ResizeObserver(function () {
        if (stage.clientHeight === height) return;
        height = stage.clientHeight;
        window.dispatchEvent(new Event("resize"));
      }).observe(stage);
    }
    new MutationObserver(check).observe(stage, { childList: true, attributes: true, subtree: true,
      attributeFilter: ["data-width", "data-height"] });
    check();
  }

  // While Find has text its match count and buttons need the room the
  // Notes, Copy and Present buttons take.
  function watchFind(find) {
    var root = document.documentElement;
    function sync() { root.toggleAttribute("data-finding", find.value.length > 0); }
    find.addEventListener("input", sync);
    find.addEventListener("change", sync);
    find.addEventListener("keyup", sync);
    var count = byId("findCount");
    if (count) new MutationObserver(sync).observe(count, { childList: true, characterData: true, subtree: true });
    sync();
  }

  function addControls() {
    var toolbar = document.querySelector(".toolbar");
    var identity = document.querySelector(".identity");
    var settings = byId("settingsButton");
    var statusBar = document.querySelector(".status");
    if (!toolbar || !identity || !settings || !statusBar) return;

    // The first row's buttons: they keep their ids and handlers, and move
    // back into the toolbar when the page is wider than a phone.
    var moved = ["themeButton", "settingsButton", "editorButton", "openButton"].map(byId).filter(Boolean);
    var actions = el("div", { class: "phone-actions", role: "group" });

    // Copy the slide's text: the desktop has the shortcut only.
    copyButton = el("button", { id: "androidCopyButton", class: "button button-ghost android-icon-button doc-control",
      type: "button" }, [icon("M5.5 5.5h7a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1h-7a1 1 0 0 1-1-1v-6a1 1 0 0 1 1-1zM11 3.5V3a1 1 0 0 0-1-1H3.5a1 1 0 0 0-1 1v6.5a1 1 0 0 0 1 1H4")]);
    copyButton.addEventListener("click", function () { press("C", { ctrlKey: true, shiftKey: true }); });
    toolbar.insertBefore(copyButton, byId("presentButton"));

    // Previous and next slide, beside the slide counter.
    var counter = byId("slideCounter");
    var previous = el("button", { id: "androidPrevious", class: "button button-secondary android-step", type: "button" }, []);
    var next = el("button", { id: "androidNext", class: "button button-secondary android-step", type: "button" }, []);
    previous.addEventListener("click", function () { press("PageUp"); });
    next.addEventListener("click", function () { press("PageDown"); });
    counter.parentNode.insertBefore(previous, counter);
    counter.parentNode.appendChild(next);
    // The ends are dimmed: the first slide has no previous, the last no next.
    function ends() {
      var numbers = (counter.textContent.match(/\d+/g) || []).map(Number);
      var here = numbers[0];
      var total = numbers[numbers.length - 1];
      previous.disabled = !(numbers.length >= 2 && here > 1);
      next.disabled = !(numbers.length >= 2 && here < total);
    }
    new MutationObserver(ends).observe(counter, { childList: true, characterData: true, subtree: true });
    ends();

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
    var field = find.closest(".search-field") || find.parentNode;
    field.parentNode.insertBefore(findNext, field.nextSibling);
    field.parentNode.insertBefore(findPrevious, findNext);
    watchFind(find);

    var slides = setUpSlidesSheet(statusBar);
    slidesSheet = slides ? slides.sheet : null;

    function place() {
      if (phone.matches) {
        moved.forEach(function (button) { actions.appendChild(button); });
        if (!actions.parentNode) identity.parentNode.insertBefore(actions, identity.nextSibling);
      } else if (actions.parentNode) {
        moved.forEach(function (button) { toolbar.appendChild(button); });
        actions.parentNode.removeChild(actions);
      }
      if (slides) slides.place();
    }
    place();
    if (phone.addEventListener) phone.addEventListener("change", place);
    else if (phone.addListener) phone.addListener(place);

    label();
    new MutationObserver(label).observe(document.documentElement, { attributes: true, attributeFilter: ["lang"] });
    // The reader sets the settings button's name again with its language.
    new MutationObserver(label).observe(settings, { attributes: true, attributeFilter: ["aria-label", "title"] });
    watchSlideShape();
  }


  // Escape closes an open sheet, and Tab goes round the sheet's controls
  // only: the page behind it is dimmed and out of reach, as for a finger.
  var FOCUSABLE = "a[href], button:not([disabled]), input:not([disabled]), [tabindex]:not([tabindex='-1'])";

  document.addEventListener("keydown", function (event) {
    if (!sheet) return;
    if (event.key === "Escape") {
      event.preventDefault();
      event.stopPropagation();
      closeSheet(true);
    } else if (event.key === "Tab" && !event.altKey && !event.ctrlKey && !event.metaKey) {
      var targets = Array.prototype.filter.call(sheet.element.querySelectorAll(FOCUSABLE), function (node) {
        return node.getClientRects().length > 0;
      });
      if (!targets.length) return;
      var index = targets.indexOf(document.activeElement);
      var step = event.shiftKey
        ? targets[index <= 0 ? targets.length - 1 : index - 1]
        : targets[index < 0 || index === targets.length - 1 ? 0 : index + 1];
      event.preventDefault();
      event.stopPropagation();
      step.focus();
    }
  }, true);

  // ------------------------------------------------------ back

  // Back closes what is open, in the order a person would expect, and says
  // whether it did; when nothing is open the app leaves.
  function back() {
    var dialog = byId("linkDialog");
    if (dialog && !dialog.hidden) {
      byId("linkCancel").click();
      return true;
    }
    if (closeSheet(true)) return true;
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
    return !!((dialog && !dialog.hidden) || sheet || (settings && !settings.hidden) ||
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
    ["linkDialog", "settingsPanel"].forEach(function (id) {
      var node = byId(id);
      if (node) observer.observe(node, { attributes: true, attributeFilter: ["hidden"] });
    });
  }

  // The app's first message can bring the slide before DOMContentLoaded. It
  // answers reader.js, so the page's own elements are there by then, and the
  // buttons go in before the slide is drawn, not after it.
  var controlsBegun = false;

  function beginControls() {
    if (controlsBegun) return;
    controlsBegun = true;
    addControls();
    watchBack();
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", beginControls);
  else beginControls();

  window.LeanSlidesAndroid = Object.freeze({
    connected: function () { return port !== null; },
    back: back
  });
})();
