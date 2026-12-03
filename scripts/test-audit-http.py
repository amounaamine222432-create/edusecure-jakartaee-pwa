#!/usr/bin/env python3
"""Validate deployed REST problem responses without requiring third-party packages."""
import json
import os
import urllib.request
import urllib.error

base = os.environ.get("EDUSECURE_API_URL", "http://localhost:8080/api").rstrip("/")


def problem(path, body, expected):
    request = urllib.request.Request(base + path, data=json.dumps(body).encode(),
                                     headers={"Content-Type": "application/json"}, method="POST")
    try:
        urllib.request.urlopen(request, timeout=15)
    except urllib.error.HTTPError as response:
        assert response.code == expected, response.code
        assert response.headers.get_content_type() == "application/problem+json"
        data = json.load(response)
        assert data["status"] == expected and data["type"] == "about:blank"
        assert data["instance"].startswith("urn:uuid:") and data["title"] and data["detail"]
        assert response.headers.get("Cache-Control") == "no-store"
        assert "Exception" not in data["detail"] and "java." not in data["detail"]
        return
    raise AssertionError("Expected an HTTP error")


problem("/documents/verify", {}, 400)
problem("/documents/verify", {"documentId": "00000000-0000-0000-0000-000000000000", "contentBase64": "YQ=="}, 404)
print("PASS: deployed REST problem responses")
