// EduSecure - Public static resources only.

const CACHE_PREFIX = "edusecure-static-";
const CACHE_NAME = CACHE_PREFIX + "v2";

const STATIC_ASSETS = [
  "/",
  "/index.html",
  "/manifest.json",
  "/register-sw.js",
  "/icons/icon-192.png",
  "/icons/icon-512.png"
];

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME)
      .then((cache) => cache.addAll(
        STATIC_ASSETS.map((path) =>
          new Request(path, {
            credentials: "omit",
            cache: "reload",
            redirect: "error"
          })
        )
      ))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(
        keys
          .filter((key) =>
            key.startsWith(CACHE_PREFIX) &&
            key !== CACHE_NAME
          )
          .map((key) => caches.delete(key))
      ))
      .then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  const url = new URL(request.url);

  if (
    request.method !== "GET" ||
    url.origin !== self.location.origin ||
    url.search !== "" ||
    url.pathname.startsWith("/api/") ||
    url.pathname.startsWith("/iam/") ||
    !STATIC_ASSETS.includes(url.pathname) ||
    request.headers.has("Authorization")
  ) {
    return;
  }

  event.respondWith(
    caches.open(CACHE_NAME)
      .then((cache) => cache.match(request))
      .then((cached) => cached || fetch(request))
  );
});
