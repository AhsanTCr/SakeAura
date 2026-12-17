(function () {
  if (window.__sakeAuraScanDone) return;
  window.__sakeAuraScanDone = true;

  function scanForProxy() {
    try {
      const hasProxyGlobals = Boolean(
        window.__uv$config ||
        window.__scramjet$config ||
        window.__rh ||
        window.__corrosion ||
        window.__croxy
      );
      const titleText = (document.title || "").slice(0, 300);
      const bodySample = (document.body && document.body.innerText ? document.body.innerText : "").slice(0, 1800);
      const combined = (titleText + " " + bodySample).toLowerCase();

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
      }
    } catch (e) {
      // ignore cross-origin or restricted frame errors
    }
  }

  scanForProxy();
  setTimeout(scanForProxy, 900);
})();
