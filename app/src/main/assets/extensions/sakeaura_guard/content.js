(function () {
  if (window.__sakeAuraScanDone) return;
  window.__sakeAuraScanDone = true;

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

  scanPage();
  setTimeout(scanPage, 900);
  setTimeout(scanPage, 2200);
})();
