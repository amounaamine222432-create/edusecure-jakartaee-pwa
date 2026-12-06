from playwright.sync_api import sync_playwright

BASE = "http://127.0.0.1:18082"

EXPECTED = {
    "/",
    "/index.html",
    "/manifest.json",
    "/register-sw.js",
    "/icons/icon-192.png",
    "/icons/icon-512.png",
}

with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    context = browser.new_context()
    page = context.new_page()


    # Prepare old caches before service worker registration.
    page.route(
        "**/register-sw.js",
        lambda route: route.fulfill(
            status=200,
            content_type="application/javascript",
            body=""
        )
    )

    page.goto(BASE)

    page.evaluate("""
        async () => {
            await caches.open("edusecure-static-v1");
            await caches.open("unrelated-test-cache");
        }
    """)

    page.unroute("**/register-sw.js")

    response = page.goto(BASE)
    assert response.status == 200

    assert page.title() == "EduSecure"

    print("PWA_BROWSER_PAGE_PASS")

    page.evaluate("navigator.serviceWorker.ready")

    page.wait_for_function(
        "navigator.serviceWorker.controller !== null",
        timeout=30000
    )

    print("PWA_SERVICE_WORKER_ACTIVE_PASS")

    names = page.evaluate("caches.keys()")

    assert "edusecure-static-v1" not in names
    assert "edusecure-static-v2" in names
    assert "unrelated-test-cache" in names

    print("PWA_LEGACY_CACHE_REMOVAL_PASS")
    print("PWA_UNRELATED_CACHE_PRESERVATION_PASS")


    def cached_paths():
        return set(page.evaluate("""
            async () => {
                const cache = await caches.open(
                    "edusecure-static-v2"
                );
                const requests = await cache.keys();
                return requests.map(
                    r => new URL(r.url).pathname
                );
            }
        """))

    assert cached_paths() == EXPECTED

    print("PWA_STATIC_CACHE_ALLOWLIST_PASS")

    status = page.evaluate("""
        async () => {
            const r = await fetch("/api/health");
            return r.status;
        }
    """)

    assert status == 200

    status = page.evaluate("""
        async () => {
            const r = await fetch("/api/iam/me");
            return r.status;
        }
    """)

    assert status in (401, 403)

    assert cached_paths() == EXPECTED

    print("PWA_API_IAM_CACHE_EXCLUSION_PASS")

    page.evaluate("""
        async () => {
            await caches.open("unrelated-test-cache");
        }
    """)

    context.set_offline(True)

    page.reload(wait_until="load")

    assert page.title() == "EduSecure"
    assert page.locator("h1").inner_text() == "EduSecure"

    print("PWA_OFFLINE_NAVIGATION_PASS")

    offline_api_rejected = page.evaluate("""
        async () => {
            try {
                await fetch("/api/health", {
                    cache: "no-store"
                });
                return false;
            } catch {
                return true;
            }
        }
    """)

    assert offline_api_rejected

    print("PWA_OFFLINE_API_NOT_CACHED_PASS")

    context.set_offline(False)

    browser.close()

print("PWA_BROWSER_ACCEPTANCE_SUCCESS")
