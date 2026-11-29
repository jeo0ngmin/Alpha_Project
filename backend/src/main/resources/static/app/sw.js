// 홈 화면에 추가할 수 있게 하는 최소한의 서비스 워커.
// 사진·분석 결과는 저장하지 않는다. 화면 파일만 네트워크가 끊겼을 때 대신 쓴다.
const CACHE = "medimate-web-v5";
const SHELL = ["./", "index.html", "style.css", "app.js", "api.js", "auth.js", "doses.js", "image.js", "speech.js",
  "logo.png", "icon-192.png", "manifest.webmanifest"];

self.addEventListener("install", (event) => {
  event.waitUntil(caches.open(CACHE).then((cache) => cache.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener("activate", (event) => {
  event.waitUntil(caches.keys()
    .then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k))))
    .then(() => self.clients.claim()));
});

self.addEventListener("fetch", (event) => {
  const url = new URL(event.request.url);
  // 같은 주소의 웹앱 파일만 다룬다. API 요청은 건드리지 않는다
  if (event.request.method !== "GET" || url.origin !== location.origin || !url.pathname.startsWith("/app/")) {
    return;
  }
  // 항상 새 파일을 먼저 받고, 연결이 안 될 때만 저장해 둔 것을 쓴다
  event.respondWith(fetch(event.request)
    .then((response) => {
      const copy = response.clone();
      caches.open(CACHE).then((cache) => cache.put(event.request, copy));
      return response;
    })
    .catch(() => caches.match(event.request)));
});
