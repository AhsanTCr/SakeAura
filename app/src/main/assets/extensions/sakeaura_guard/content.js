(function () {
  if (window.__sakeAuraScanDone) return;
  window.__sakeAuraScanDone = true;

  const MAX_CAPTURE_CHARS = 2200000;

  function scanPage() {
    try {
      const host = (location.hostname || "").toLowerCase();
      if (
        host === "wikipedia.org" || host.endsWith(".wikipedia.org") ||
        host === "developer.mozilla.org" || host === "developer.android.com"
      ) {
        return;
      }

      const hasProxyGlobals = Boolean(
        window.__uv$config ||
        window.__scramjet$config ||
        window.__rh ||
        window.__corrosion ||
        window.__croxy
      );
      const titleText = (document.title || "").slice(0, 300);
      const metaDesc = (document.querySelector('meta[name="description"]')?.getAttribute("content") || "").slice(0, 400);
      const bodySample = (document.body && document.body.innerText ? document.body.innerText : "").slice(0, 2400);
      const combined = (titleText + " " + metaDesc + " " + bodySample).toLowerCase();

      const hasUrlForm = Boolean(
        document.querySelector(
          'form input[type="url"], form input[name="url"], form input[name="u"], form input[placeholder*="http"], form input[placeholder*="URL"], form input[placeholder*="Enter URL"]'
        )
      );

      const proxyPhraseMatch = /(free web proxy|online web proxy|anonymous web proxy|unblock any website|enter url to unblock|ultraviolet web proxy|rammerhead browser|croxyproxy|blockaway)/i.test(combined);
      const urlFormWithProxyText = hasUrlForm && /(web proxy|unblock|anonymously|hide your ip|bypass filter|surf anonymously)/i.test(combined);

      if (hasProxyGlobals || proxyPhraseMatch || urlFormWithProxyText) {
        browser.runtime.sendMessage({
          type: "PROXY_DETECTED",
          url: location.href
        });
        return;
      }

      const nudifyOrAdultDomMatch = /(undress\s*(?:ai|app|any|girl|woman|photo|image|free|online|now)|ai\s*undress|nudif(?:y|ier|ying)|deepnude|clothoff|remove\s*clothes\s*(?:ai|app|photo|from)|clothes\s*remover|nsfw\s*ai\s*(?:generator|girlfriend|chat)|free\s*porn\s*videos|18\+\s*adult\s*(?:only|site)|enter\s*if\s*you\s*are\s*(?:over\s*)?18|live\s*sex\s*cams)/i.test(combined);

      if (nudifyOrAdultDomMatch) {
        browser.runtime.sendMessage({
          type: "ADULT_DETECTED",
          url: location.href
        });
      }
    } catch (e) {
      // ignore cross-origin or restricted frame errors
    }
  }

  const DARK_STYLE_ID = "sakeaura-auto-dark-style";

  function isPageAlreadyDark() {
    try {
      const schemeMeta = document.querySelector('meta[name="color-scheme"]');
      if (schemeMeta) {
        const val = (schemeMeta.getAttribute("content") || "").toLowerCase();
        if (val.trim() === "dark") return true;
      }
      const candidates = [document.body, document.documentElement];
      for (const el of candidates) {
        if (!el) continue;
        const bg = window.getComputedStyle(el).backgroundColor || "";
        const m = bg.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([0-9.]+))?\)/i);
        if (!m) continue;
        const alpha = m[4] === undefined ? 1 : parseFloat(m[4]);
        if (alpha < 0.2) continue;
        const r = parseInt(m[1], 10);
        const g = parseInt(m[2], 10);
        const b = parseInt(m[3], 10);
        const lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
        return lum < 0.30;
      }
    } catch (e) {}
    return false;
  }

  function applyDarkWebMode(enabled) {
    try {
      const root = document.documentElement;
      if (!root) return;
      let styleEl = document.getElementById(DARK_STYLE_ID);
      if (!enabled || isPageAlreadyDark()) {
        root.removeAttribute("data-sakeaura-dark");
        if (styleEl && styleEl.parentNode) styleEl.parentNode.removeChild(styleEl);
        return;
      }
      if (!styleEl) {
        styleEl = document.createElement("style");
        styleEl.id = DARK_STYLE_ID;
        styleEl.textContent =
          'html[data-sakeaura-dark="1"]{color-scheme:dark!important;filter:invert(0.92) hue-rotate(180deg)!important;background-color:#121212!important;}' +
          'html[data-sakeaura-dark="1"] img,html[data-sakeaura-dark="1"] video,html[data-sakeaura-dark="1"] picture,html[data-sakeaura-dark="1"] canvas,html[data-sakeaura-dark="1"] iframe,html[data-sakeaura-dark="1"] [style*="background-image"]{filter:invert(1) hue-rotate(180deg)!important;}';
        (document.head || root).appendChild(styleEl);
      }
      root.setAttribute("data-sakeaura-dark", "1");
    } catch (e) {}
  }

  function applyTextZoom(percent) {
    try {
      const root = document.documentElement;
      if (!root) return;
      const numeric = Number(percent);
      if (!Number.isFinite(numeric) || numeric === 100) {
        root.style.zoom = "";
        return;
      }
      const clamped = Math.max(80, Math.min(150, numeric));
      root.style.zoom = String(clamped / 100);
    } catch (e) {}
  }

  function setupCapturePort() {
    if (window !== window.top) return;
    if (!location.href || (!location.href.startsWith("http://") && !location.href.startsWith("https://") && !location.href.startsWith("file://"))) {
      return;
    }
    try {
      const capturePort = browser.runtime.connect({ name: "sakeaura_page_capture" });
      capturePort.onMessage.addListener(async (msg) => {
        if (!msg || !msg.type) return;
        if (msg.type === "SET_DARK_WEB_MODE") {
          applyDarkWebMode(Boolean(msg.enabled));
          return;
        }
        if (msg.type === "SET_TEXT_ZOOM") {
          applyTextZoom(msg.zoomPercent);
          return;
        }
        if (!msg.requestId) return;
        if (msg.type === "CAPTURE_DOM") {
          try {
            const rawHtml = document.documentElement ? document.documentElement.outerHTML : "";
            const html = rawHtml.length > MAX_CAPTURE_CHARS ? rawHtml.slice(0, MAX_CAPTURE_CHARS) : rawHtml;
            capturePort.postMessage({
              type: "CAPTURE_DOM_RESULT",
              requestId: msg.requestId,
              ok: html.length > 0,
              url: location.href,
              title: (document.title || "").slice(0, 140),
              html: html
            });
          } catch (err) {
            capturePort.postMessage({
              type: "CAPTURE_DOM_RESULT",
              requestId: msg.requestId,
              ok: false,
              url: location.href,
              title: "",
              html: ""
            });
          }
        } else if (msg.type === "FETCH_HTML" && msg.url) {
          try {
            const resp = await fetch(msg.url, {
              method: "GET",
              credentials: "include",
              redirect: "follow",
              headers: { "Accept": "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8" }
            });
            const contentType = (resp.headers.get("content-type") || "").toLowerCase();
            if (!resp.ok) {
              capturePort.postMessage({
                type: "FETCH_HTML_RESULT",
                requestId: msg.requestId,
                ok: false,
                status: resp.status,
                finalUrl: resp.url || msg.url,
                contentType: contentType,
                html: ""
              });
              return;
            }
            if (contentType && !contentType.includes("text/html") && !contentType.includes("application/xhtml")) {
              capturePort.postMessage({
                type: "FETCH_HTML_RESULT",
                requestId: msg.requestId,
                ok: false,
                status: resp.status,
                finalUrl: resp.url || msg.url,
                contentType: contentType,
                html: ""
              });
              return;
            }
            const text = await resp.text();
            capturePort.postMessage({
              type: "FETCH_HTML_RESULT",
              requestId: msg.requestId,
              ok: text.length > 0 && text.length <= MAX_CAPTURE_CHARS,
              status: resp.status,
              finalUrl: resp.url || msg.url,
              contentType: contentType,
              html: text.length <= MAX_CAPTURE_CHARS ? text : text.slice(0, MAX_CAPTURE_CHARS)
            });
          } catch (err) {
            capturePort.postMessage({
              type: "FETCH_HTML_RESULT",
              requestId: msg.requestId,
              ok: false,
              status: 0,
              finalUrl: msg.url,
              contentType: "",
              html: ""
            });
          }
        }
      });
    } catch (e) {
      // Safe fallback when runtime port is unavailable
    }
  }

  scanPage();
  setupCapturePort();
  setTimeout(scanPage, 900);
  setTimeout(scanPage, 2200);
})();
