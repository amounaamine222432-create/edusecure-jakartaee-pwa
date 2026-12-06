import json
import urllib.request
import urllib.error
from pathlib import Path

DIRECT = "http://127.0.0.1:18081"
PROXY = "http://127.0.0.1:18082"
SOURCE = Path("frontend/pwa")

def request(base, path, host=None, method="GET"):
    headers = {"Host": host} if host else {}
    req = urllib.request.Request(
        base + path, headers=headers, method=method
    )
    try:
        with urllib.request.urlopen(req, timeout=10) as r:
            return r.status, r.headers, r.read()
    except urllib.error.HTTPError as e:
        return e.code, e.headers, e.read()

assets = {
    "/": "index.html",
    "/index.html": "index.html",
    "/manifest.json": "manifest.json",
    "/register-sw.js": "register-sw.js",
    "/service-worker.js": "service-worker.js",
    "/icons/icon-192.png": "icons/icon-192.png",
    "/icons/icon-512.png": "icons/icon-512.png",
}

for base, host in [(DIRECT, "web"), (PROXY, None)]:
    for url, filename in assets.items():
        status, headers, body = request(base, url, host)
        assert status == 200, (url, status)
        assert body == (SOURCE / filename).read_bytes(), url
        print("PWA_RESOURCE_PASS:", base, url)

for path in (
    "/WEB-INF/web.xml",
    "/WEB-INF/jboss-web.xml",
    "/META-INF/MANIFEST.MF",
    "/missing-file.js",
    "/api/health",
):
    status, _, _ = request(DIRECT, path, "web")
    assert status == 404, (path, status)

print("PWA_RESOURCE_ISOLATION_PASS")

status, _, _ = request(DIRECT, "/index.html", "api")
assert status == 404, status

print("API_VIRTUAL_HOST_ISOLATION_PASS")

for method in ("POST", "PUT", "DELETE", "PATCH"):
    status, _, _ = request(
        DIRECT, "/index.html", "web", method
    )
    assert status in (403, 405), (method, status)

print("PWA_HTTP_METHOD_SECURITY_PASS")

status, _, body = request(
    DIRECT, "/index.html", "web", "HEAD"
)
assert status == 200 and not body

print("PWA_HEAD_METHOD_PASS")

status, headers, body = request(PROXY, "/")
assert status == 200
assert headers.get("X-Content-Type-Options") == "nosniff"
assert headers.get("X-Frame-Options") == "DENY"
assert headers.get("Strict-Transport-Security")

csp = headers.get("Content-Security-Policy", "")
assert "default-src 'self'" in csp
assert "frame-ancestors 'none'" in csp

print("PWA_PROXY_SECURITY_HEADERS_PASS")

status, headers, _ = request(PROXY, "/service-worker.js")
assert status == 200
assert "no-cache" in headers.get("Cache-Control", "")

print("SERVICE_WORKER_CACHE_POLICY_PASS")

status, headers, body = request(PROXY, "/api/health")
assert status == 200
assert json.loads(body)["status"] == "UP"
assert "no-store" in headers.get("Cache-Control", "")

print("API_HEALTH_AND_NO_STORE_PASS")

status, _, _ = request(PROXY, "/api/iam/me")
assert status in (401, 403), status

print("IAM_UNAUTHENTICATED_REJECTION_PASS")

# Validate security headers directly and through Nginx.
for base, host in [(DIRECT, "web"), (PROXY, None)]:
    status, headers, _ = request(base, "/", host)

    assert status == 200

    expected = {
        "X-Content-Type-Options": "nosniff",
        "X-Frame-Options": "DENY",
        "Referrer-Policy": "strict-origin-when-cross-origin",
    }

    for name, value in expected.items():
        assert headers.get_all(name) == [value], name

    csp = headers.get_all("Content-Security-Policy")
    assert csp and len(csp) == 1

    for directive in (
        "default-src 'self'",
        "object-src 'none'",
        "frame-ancestors 'none'",
        "base-uri 'none'",
        "form-action 'self'",
    ):
        assert directive in csp[0], directive

    permissions = headers.get("Permissions-Policy", "")

    for directive in (
        "camera=()",
        "microphone=()",
        "geolocation=()",
    ):
        assert directive in permissions, directive

    print("SECURITY_HEADERS_UNIQUE_PASS:", base)

# Validate resource MIME types.
mime_types = {
    "/index.html": {"text/html"},
    "/manifest.json": {
        "application/json",
        "application/manifest+json",
    },
    "/register-sw.js": {
        "application/javascript", "text/javascript",
    },
    "/service-worker.js": {
        "application/javascript", "text/javascript",
    },
    "/icons/icon-192.png": {"image/png"},
    "/icons/icon-512.png": {"image/png"},
}

for base, host in [(DIRECT, "web"), (PROXY, None)]:
    for path, allowed in mime_types.items():
        status, headers, _ = request(base, path, host)

        assert status == 200
        assert headers.get_content_type() in allowed, path

        print("PWA_MIME_TYPE_PASS:", base, path)

    status, _, body = request(base, "/manifest.json", host)
    assert status == 200

    manifest = json.loads(body)

    assert manifest["start_url"] == "/"
    assert manifest["scope"] == "/"
    assert manifest["display"] == "standalone"

    print("PWA_MANIFEST_VALIDATION_PASS:", base)

print("PWA_EXTENDED_HTTP_SECURITY_PASS")

print("PWA_WILDFLY_HTTP_ACCEPTANCE_SUCCESS")
