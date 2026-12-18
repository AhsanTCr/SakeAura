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

function isAllowlistedHost(host) {
  return INFRA_ALLOWLIST.some((d) => host === d || host.endsWith("." + d));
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

    const scrubbedUrl = scrubSafeWords(decoded);
    if (STRICT_ADULT_URL_REGEX.test(scrubbedUrl)) {
      return { blocked: true, reason: "ADULT_OR_NUDIFY_URL", category: "ADULT_REQUEST_BLOCKED" };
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
    return {};
  },
  {
    urls: ["<all_urls>"],
    types: ["main_frame", "sub_frame", "xmlhttprequest", "script", "websocket", "other"]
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
