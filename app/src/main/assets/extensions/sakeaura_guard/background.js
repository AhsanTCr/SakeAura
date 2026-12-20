const INFRA_ALLOWLIST = [
  "envoyproxy.io", "haproxy.org", "nginx.org", "mitmproxy.org",
  "proxyman.io", "charlesproxy.com", "squid-cache.org", "traefik.io",
  "caddyserver.com", "developer.mozilla.org", "developer.android.com"
];

const BARE_PROXY_ROOTS = [
  "proxy", "proxies", "unblock", "unblocker", "unblockers",
  "bypass", "anonymizer", "anonymiser", "webproxy", "surfproxy"
];

const PROXY_ENGINE_STEMS = [
  "croxyproxy", "blockaway", "proxyium", "proxysite", "rammerhead",
  "ultraviolet", "womginx", "holyunblocker", "holyub", "dogeproxy",
  "interstellarproxy", "shuttleproxy", "nebulaproxy", "scramjet",
  "corrosion", "glype", "miniproxy", "phproxy", "filterbypass",
  "hidemyass", "hideip", "plainproxies", "4everproxy", "megaproxy",
  "anonymouse", "stealthsurf", "kproxy", "proxynova", "proxify",
  "fastproxy"
];

const PROXY_PATH_SIGNATURES = [
  "/uv/service/", "/service/hvtrs", "/service/hvvr", "/uv/uv.",
  "/scramjet/", "/womginx/", "/corrosion/", "/rh/", "/rammerhead/",
  "/bare/", "/browse.php", "/includes/process.php", "/miniproxy.php",
  "/nph-proxy.cgi", "/proxy.php", "/webproxy/", "/unblocker/"
];

const DISPOSABLE_TLDS = [
  ".win", ".gd", ".cc", ".ws", ".to", ".is", ".su", ".pw", ".cx",
  ".gg", ".lat", ".uno", ".ink", ".cfd", ".sbs", ".cyou", ".quest",
  ".rest", ".top", ".xyz", ".icu", ".buzz", ".click", ".tk", ".ml",
  ".ga", ".cf", ".gq", ".lol", ".club", ".live", ".online", ".site",
  ".workers.dev", ".pages.dev", ".vercel.app", ".netlify.app",
  ".replit.app", ".fly.dev", ".github.io"
];

const PROXY_QUALIFIERS = [
  "web", "site", "sites", "surf", "surfer", "browser", "hub", "zone",
  "portal", "free", "fast", "school", "online", "net", "now", "go",
  "pro", "vip", "mirror", "safe", "ssl", "onion", "stealth", "anon",
  "anonymous", "filter", "tube", "games", "all", "app", "get", "my"
];

const DOH_ENDPOINTS = [
  "dns.google", "cloudflare-dns.com", "mozilla.cloudflare-dns.com",
  "dns.quad9.net", "doh.opendns.com", "dns.adguard.com",
  "dns.nextdns.io", "doh.cleanbrowsing.org"
];

const ADULT_HOST_KEYWORDS = [
  "undress", "nudify", "nudifier", "deepnude", "clothoff", "clothes-off",
  "clothremover", "clothesremover", "nudeai", "ainude", "fakenude",
  "soulgen", "pornpen", "pornworks", "porngen", "spicychat", "crushon",
  "candy.ai", "candyai", "seduced.ai", "seducedai", "dreamgf", "muah.ai",
  "pornhub", "xvideos", "xnxx", "xhamster", "redtube", "youporn",
  "chaturbate", "onlyfans", "spankbang", "brazzers", "rule34",
  "nhentai", "hanime", "hentai", "erome", "cam4", "bongacams",
  "stripchat", "livejasmin", "myfreecams", "eporner", "fapello",
  "coomer", "kemono", "simpcity", "camsoda", "jerkmate", "motherless",
  "beeg", "tnaflix", "tube8", "youjizz", "drtuber", "xtube", "javhd",
  "missav", "njav", "e-hentai", "exhentai", "gelbooru", "danbooru",
  "porn", "xxx", "nsfw", "escort", "camgirl"
];

const SAFE_WORD_EXCLUSIONS = [
  "sussex", "essex", "wessex", "middlesex", "laundress", "sexeducation", "headdress"
];

const STRICT_ADULT_URL_REGEX = /(?:^|[^a-z0-9])(undress(?:ing|er|app|ai|me)?|nudif(?:y|ier|ying|me)|deepnude|clothoff|cloth[-_ ]?remover|clothes[-_ ]?remover|remove[-_ ]?clothes|porn(?:hub|pen|works)?|xxx|hentai|nsfw|xvideos|xnxx|xhamster|redtube|youporn|onlyfans|chaturbate|rule34|nhentai|stripchat|bongacams|livejasmin|erome|fapello|camgirl|sex[-_ ]?cam)(?:[^a-z0-9]|$)/i;

function isTrustedSearchHost(host) {
  return host === "google.com" || host.endsWith(".google.com") ||
    host === "duckduckgo.com" || host.endsWith(".duckduckgo.com") ||
    host === "search.brave.com" ||
    host === "bing.com" || host.endsWith(".bing.com");
}

function scrubSafeWords(text) {
  let out = (text || "").toLowerCase();
  for (const w of SAFE_WORD_EXCLUSIONS) {
    out = out.split(w).join(" ");
  }
  return out;
}

let customAllowlist = [];
let customBlocklist = [];

function matchesDomainList(host, list) {
  const clean = (host || "").toLowerCase().trim().replace(/\.$/, "").replace(/^www\./, "");
  if (!clean || !Array.isArray(list) || list.length === 0) return false;
  return list.some((d) => clean === d || clean.endsWith("." + d));
}

function isAllowlistedHost(host) {
  return INFRA_ALLOWLIST.some((d) => host === d || host.endsWith("." + d)) ||
    matchesDomainList(host, customAllowlist);
}

function hostLooksLikeProxy(host) {
  const clean = (host || "").toLowerCase().trim().replace(/\.$/, "");
  if (!clean || isAllowlistedHost(clean)) return false;
  const labels = clean.split(".").filter(Boolean);
  if (labels.length < 2) return false;
  const rootLabels = labels.slice(0, -1).filter((l) => !["www", "m", "mobile", "app", "web"].includes(l));
  const hostBody = rootLabels.join(".");
  if (!hostBody) return false;
  if (rootLabels.some((l) => BARE_PROXY_ROOTS.includes(l))) return true;
  if (PROXY_ENGINE_STEMS.some((s) => hostBody.includes(s))) return true;
  const tokens = rootLabels.flatMap((l) => l.split(/[-_]/)).filter(Boolean);
  const hasRoot = tokens.some((t) => BARE_PROXY_ROOTS.includes(t)) || BARE_PROXY_ROOTS.some((r) => hostBody.includes(r));
  if (!hasRoot) return false;
  if (DISPOSABLE_TLDS.some((tld) => clean.endsWith(tld))) return true;
  return tokens.some((t) => PROXY_QUALIFIERS.includes(t)) ||
    PROXY_QUALIFIERS.some((q) => BARE_PROXY_ROOTS.some((r) => hostBody.includes(r + q) || hostBody.includes(q + r)));
}

function isBlockedRequest(rawUrl) {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol === "file:" || parsed.protocol === "about:") {
      return { blocked: false, reason: null, category: null };
    }
    const host = parsed.hostname.toLowerCase();
    let decoded = rawUrl.toLowerCase();
    try { decoded = decodeURIComponent(rawUrl).toLowerCase(); } catch (e) {}

    if (DOH_ENDPOINTS.some((d) => host === d || host.endsWith("." + d)) || decoded.includes("/dns-query")) {
      return { blocked: true, reason: "DOH_BYPASS", category: "PROXY_REQUEST_BLOCKED" };
    }
    const scrubbedUrl = scrubSafeWords(decoded);
    if (STRICT_ADULT_URL_REGEX.test(scrubbedUrl)) {
      return { blocked: true, reason: "ADULT_OR_NUDIFY_URL", category: "ADULT_REQUEST_BLOCKED" };
    }
    if (host && matchesDomainList(host, customBlocklist)) {
      return { blocked: true, reason: "CUSTOM_BLOCKLIST", category: "CUSTOM_RULE_BLOCKED" };
    }
    if (host && matchesDomainList(host, customAllowlist)) {
      return { blocked: false, reason: null, category: null };
    }
    if (PROXY_PATH_SIGNATURES.some((sig) => decoded.includes(sig)) ||
        decoded.includes("hvtrs8:") || decoded.includes("hvtrs8/")) {
      return { blocked: true, reason: "PROXY_PATH", category: "PROXY_REQUEST_BLOCKED" };
    }
    if (hostLooksLikeProxy(host)) {
      return { blocked: true, reason: "PROXY_HOST", category: "PROXY_REQUEST_BLOCKED" };
    }
    const query = (parsed.search || "").toLowerCase();
    if (query.includes("__cpo=") || query.includes("cdurl=") || query.includes("proxy_url=")) {
      return { blocked: true, reason: "PROXY_FORWARD", category: "PROXY_REQUEST_BLOCKED" };
    }
    for (const key of ["u", "url", "target", "dest", "q"]) {
      const val = parsed.searchParams.get(key);
      if (val && (val.startsWith("aHR0c") || val.startsWith("hvtrs8"))) {
        return { blocked: true, reason: "PROXY_ENCODED_TARGET", category: "PROXY_REQUEST_BLOCKED" };
      }
    }

    if (host && !isTrustedSearchHost(host) && !isAllowlistedHost(host)) {
      const scrubbedHost = scrubSafeWords(host);
      if (ADULT_HOST_KEYWORDS.some((kw) => scrubbedHost.includes(kw))) {
        return { blocked: true, reason: "ADULT_OR_NUDIFY_HOST", category: "ADULT_REQUEST_BLOCKED" };
      }
    }
  } catch (e) {
    // ignore malformed URL
  }
  return { blocked: false, reason: null, category: null };
}

let trackerBlockingEnabled = true;
let darkWebPagesEnabled = false;
let siteZooms = {};

const TRACKER_HOST_SUFFIXES = [
  "doubleclick.net",
  "googlesyndication.com",
  "googleadservices.com",
  "google-analytics.com",
  "googletagmanager.com",
  "googletagservices.com",
  "scorecardresearch.com",
  "quantserve.com",
  "taboola.com",
  "outbrain.com",
  "criteo.com",
  "criteo.net",
  "pubmatic.com",
  "rubiconproject.com",
  "adnxs.com",
  "moatads.com",
  "amazon-adsystem.com",
  "hotjar.com",
  "clarity.ms",
  "mixpanel.com",
  "segment.io",
  "fullstory.com",
  "adsrvr.org",
  "casalemedia.com",
  "openx.net",
  "popads.net",
  "popcash.net",
  "propellerads.com"
];

function isLightweightTracker(rawUrl, resourceType) {
  if (!trackerBlockingEnabled || resourceType === "main_frame") return false;
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") return false;
    const host = parsed.hostname.toLowerCase();
    return TRACKER_HOST_SUFFIXES.some((suffix) => host === suffix || host.endsWith("." + suffix));
  } catch (e) {
    return false;
  }
}

const contentPorts = [];

function normalizeCaptureKey(rawUrl) {
  try {
    const parsed = new URL(rawUrl);
    return (parsed.origin + (parsed.pathname || "/")).toLowerCase().replace(/\/$/, "");
  } catch (e) {
    return (rawUrl || "").toLowerCase().split("#")[0].replace(/\/$/, "");
  }
}

function originOf(rawUrl) {
  try {
    return new URL(rawUrl).origin.toLowerCase();
  } catch (e) {
    return "";
  }
}

function normalizeZoomHost(rawUrl) {
  try {
    return new URL(rawUrl).hostname.toLowerCase().replace(/^www\./, "");
  } catch (e) {
    return "";
  }
}

function zoomForUrl(rawUrl) {
  const host = normalizeZoomHost(rawUrl);
  if (!host) return 100;
  const val = siteZooms[host];
  return typeof val === "number" ? val : 100;
}

function findBestContentPort(targetUrl, matchOriginOnly, allowWwwEquivalence) {
  const exactKey = normalizeCaptureKey(targetUrl);
  const targetOrigin = originOf(targetUrl);
  const targetHost = normalizeZoomHost(targetUrl);
  for (let i = contentPorts.length - 1; i >= 0; i--) {
    const entry = contentPorts[i];
    if (normalizeCaptureKey(entry.url) === exactKey) {
      return entry.port;
    }
  }
  if (matchOriginOnly && targetOrigin) {
    for (let i = contentPorts.length - 1; i >= 0; i--) {
      const entry = contentPorts[i];
      if (entry.origin === targetOrigin) {
        return entry.port;
      }
    }
  }
  if (allowWwwEquivalence && targetHost) {
    for (let i = contentPorts.length - 1; i >= 0; i--) {
      const entry = contentPorts[i];
      if (normalizeZoomHost(entry.url) === targetHost) {
        return entry.port;
      }
    }
  }
  return null;
}

try {
  browser.runtime.onConnect.addListener((port) => {
    if (!port || port.name !== "sakeaura_page_capture") return;
    const senderUrl = (port.sender && port.sender.url) || "";
    const entry = { port: port, url: senderUrl, origin: originOf(senderUrl) };
    contentPorts.push(entry);
    if (contentPorts.length > 16) contentPorts.shift();
    if (darkWebPagesEnabled) {
      try {
        port.postMessage({ type: "SET_DARK_WEB_MODE", enabled: true });
      } catch (e) {}
    }
    const zoomPct = zoomForUrl(senderUrl);
    if (zoomPct !== 100) {
      try {
        port.postMessage({ type: "SET_TEXT_ZOOM", zoomPercent: zoomPct });
      } catch (e) {}
    }
    port.onMessage.addListener((msg) => {
      if (!msg || !msg.type) return;
      if (msg.type === "PAGE_URL_UPDATED" && typeof msg.url === "string" && msg.url) {
        entry.url = msg.url;
        entry.origin = originOf(msg.url);
        return;
      }
      if (msg.type === "SIGNED_IN_SITE_DETECTED") {
        notifyNative({
          type: "SIGNED_IN_SITE_DETECTED",
          url: (typeof msg.url === "string" && msg.url) ? msg.url : entry.url,
          reason: typeof msg.title === "string" ? msg.title.slice(0, 140) : ""
        });
        return;
      }
      if (
        msg.type === "CAPTURE_DOM_RESULT" ||
        msg.type === "FETCH_HTML_RESULT" ||
        msg.type === "FETCH_BYTES_RESULT"
      ) {
        notifyNative(msg);
      }
    });
    port.onDisconnect.addListener(() => {
      const idx = contentPorts.indexOf(entry);
      if (idx >= 0) contentPorts.splice(idx, 1);
    });
  });
} catch (e) {
  // Safe fallback on older runtimes
}

function broadcastDarkWebMode() {
  for (let i = 0; i < contentPorts.length; i++) {
    try {
      contentPorts[i].port.postMessage({ type: "SET_DARK_WEB_MODE", enabled: darkWebPagesEnabled });
    } catch (e) {}
  }
}

function broadcastSiteZooms() {
  for (let i = 0; i < contentPorts.length; i++) {
    try {
      const entry = contentPorts[i];
      if (entry.url && entry.url.startsWith("file://")) continue;
      entry.port.postMessage({ type: "SET_TEXT_ZOOM", zoomPercent: zoomForUrl(entry.url) });
    } catch (e) {}
  }
}

try {
  const perfPort = browser.runtime.connectNative("sakeaura_guard");
  perfPort.onMessage.addListener((msg) => {
    if (!msg || !msg.type) return;
    if (msg.type === "PERF_CONFIG") {
      if (typeof msg.trackerBlocking === "boolean") {
        trackerBlockingEnabled = msg.trackerBlocking;
      }
      if (typeof msg.darkWebPages === "boolean") {
        darkWebPagesEnabled = msg.darkWebPages;
        broadcastDarkWebMode();
      }
      if (msg.siteZooms && typeof msg.siteZooms === "object") {
        siteZooms = msg.siteZooms;
        broadcastSiteZooms();
      }
      if (Array.isArray(msg.customAllowlist)) {
        customAllowlist = msg.customAllowlist.map((d) => String(d || "").toLowerCase().trim()).filter(Boolean);
      }
      if (Array.isArray(msg.customBlocklist)) {
        customBlocklist = msg.customBlocklist.map((d) => String(d || "").toLowerCase().trim()).filter(Boolean);
      }
    } else if (msg.type === "APPLY_ACTIVE_ZOOM" && typeof msg.zoomPercent === "number") {
      if (contentPorts.length > 0) {
        try {
          contentPorts[contentPorts.length - 1].port.postMessage({
            type: "SET_TEXT_ZOOM",
            zoomPercent: msg.zoomPercent
          });
        } catch (e) {}
      }
    } else if (msg.type === "CAPTURE_PAGE_DOM" && msg.requestId && msg.url) {
      const port = findBestContentPort(msg.url, true, true);
      if (!port) {
        notifyNative({ type: "CAPTURE_DOM_RESULT", requestId: msg.requestId, ok: false, url: msg.url, title: "", html: "" });
        return;
      }
      try {
        port.postMessage({ type: "CAPTURE_DOM", requestId: msg.requestId });
      } catch (e) {
        notifyNative({ type: "CAPTURE_DOM_RESULT", requestId: msg.requestId, ok: false, url: msg.url, title: "", html: "" });
      }
    } else if (msg.type === "FETCH_SAME_ORIGIN_HTML" && msg.requestId && msg.url) {
      const port = findBestContentPort(msg.url, true, false);
      if (!port) {
        notifyNative({ type: "FETCH_HTML_RESULT", requestId: msg.requestId, ok: false, status: 0, finalUrl: msg.url, contentType: "", html: "" });
        return;
      }
      try {
        port.postMessage({ type: "FETCH_HTML", requestId: msg.requestId, url: msg.url });
      } catch (e) {
        notifyNative({ type: "FETCH_HTML_RESULT", requestId: msg.requestId, ok: false, status: 0, finalUrl: msg.url, contentType: "", html: "" });
      }
    } else if (msg.type === "FETCH_SAME_ORIGIN_BYTES" && msg.requestId && msg.url) {
      const port = findBestContentPort(msg.url, true, false);
      if (!port) {
        notifyNative({ type: "FETCH_BYTES_RESULT", requestId: msg.requestId, ok: false, status: 0, finalUrl: msg.url, contentType: "", base64: "" });
        return;
      }
      try {
        port.postMessage({ type: "FETCH_BYTES", requestId: msg.requestId, url: msg.url });
      } catch (e) {
        notifyNative({ type: "FETCH_BYTES_RESULT", requestId: msg.requestId, ok: false, status: 0, finalUrl: msg.url, contentType: "", base64: "" });
      }
    }
  });
} catch (e) {
  // Safe fallback when native port is unavailable on older runtimes
}

let pendingTrackerCount = 0;
let trackerFlushTimer = null;

function flushTrackerCount() {
  if (pendingTrackerCount <= 0) return;
  const countToSend = pendingTrackerCount;
  pendingTrackerCount = 0;
  trackerFlushTimer = null;
  notifyNative({
    type: "TRACKERS_BLOCKED_BATCH",
    count: countToSend
  });
}

function recordTrackerBlocked() {
  pendingTrackerCount += 1;
  if (pendingTrackerCount >= 10) {
    if (trackerFlushTimer !== null) {
      clearTimeout(trackerFlushTimer);
      trackerFlushTimer = null;
    }
    flushTrackerCount();
  } else if (trackerFlushTimer === null) {
    trackerFlushTimer = setTimeout(flushTrackerCount, 4000);
  }
}

function notifyNative(payload) {
  try {
    browser.runtime.sendNativeMessage("sakeaura_guard", payload).catch(() => {});
  } catch (e) {
    // ignore when native listener is unavailable
  }
}

browser.webRequest.onBeforeRequest.addListener(
  (details) => {
    const check = isBlockedRequest(details.url);
    if (check.blocked) {
      notifyNative({
        type: check.category || "PROXY_REQUEST_BLOCKED",
        reason: check.reason,
        url: details.url,
        resourceType: details.type
      });
      return { cancel: true };
    }
    if (isLightweightTracker(details.url, details.type)) {
      recordTrackerBlocked();
      return { cancel: true };
    }
    return {};
  },
  {
    urls: ["<all_urls>"],
    types: ["main_frame", "sub_frame", "xmlhttprequest", "script", "websocket", "ping", "other"]
  },
  ["blocking"]
);

browser.runtime.onMessage.addListener((message, sender) => {
  if (!message) return;
  if (message.type === "PROXY_DETECTED") {
    notifyNative({
      type: "PROXY_DOM_DETECTED",
      url: message.url || (sender && sender.url) || ""
    });
  } else if (message.type === "ADULT_DETECTED") {
    notifyNative({
      type: "ADULT_DOM_DETECTED",
      url: message.url || (sender && sender.url) || ""
    });
  }
});
