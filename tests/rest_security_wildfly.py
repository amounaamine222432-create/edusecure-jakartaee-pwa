#!/usr/bin/env python3
"""Real HTTP authorization tests against an isolated WildFly instance."""

import base64
import json
import os
import urllib.error
import urllib.request
import uuid

BASE = os.environ.get(
    "EDUSECURE_TEST_REST_BASE",
    "http://127.0.0.1:18081/api"
)
ADMIN_EMAIL = os.environ.get(
    "EDUSECURE_BOOTSTRAP_ADMIN_EMAIL",
    "admin@rest-ci.invalid"
)
ADMIN_PASSWORD = os.environ["EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD"]


def request(method, path, body=None, token=None):
    headers = {
        "Host": os.environ.get(
            "EDUSECURE_TEST_REST_HOST", "api"
        ),
        "Accept": "application/json"
    }
    if body is not None:
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = "Bearer " + token

    payload = None if body is None else json.dumps(body).encode()

    req = urllib.request.Request(
        BASE + path, data=payload,
        headers=headers, method=method
    )

    try:
        response = urllib.request.urlopen(req, timeout=20)
    except urllib.error.HTTPError as error:
        response = error

    with response:
        status = response.status
        raw = response.read()
        try:
            data = json.loads(raw) if raw else {}
        except (ValueError, UnicodeDecodeError):
            data = {}

    return status, data


def expect(label, expected, actual):
    if actual != expected:
        raise AssertionError(
            f"{label}: expected HTTP {expected}, got {actual}"
        )
    print(f"PASS: {label} -> HTTP {actual}")


def login(email, password):
    status, body = request("POST", "/iam/login", {
        "email": email, "password": password
    })
    expect("Login " + email, 200, status)
    assert body.get("access_token"), "Missing access token"
    return body["access_token"]


def register(label):
    email = f"{label}-{uuid.uuid4().hex[:10]}@rest-ci.invalid"
    password = "RestCi-Only-2026-Strong!"
    status, body = request("POST", "/iam/register", {
        "email": email,
        "displayName": label,
        "password": password
    })
    expect("Register " + label, 201, status)
    return body["id"], login(email, password)


def main():
    status, _ = request("GET", "/health")
    expect("Health", 200, status)

    status, _ = request("GET", "/iam/me")
    expect("Unauthenticated /iam/me", 401, status)

    status, _ = request(
        "GET", "/iam/me", token="invalid-token"
    )
    expect("Invalid PASETO", 401, status)

    admin_token = login(ADMIN_EMAIL, ADMIN_PASSWORD)

    student_id, student_token = register("student")
    issuer_id, _ = register("issuer")
    _, other_token = register("other-student")

    # Only an administrator can grant ISSUER.
    status, _ = request(
        "PUT", f"/iam/users/{issuer_id}/roles",
        {"roles": ["ISSUER"]},
        token=admin_token
    )
    expect("Admin grants ISSUER role", 200, status)

    # Obtain a fresh token after changing the role.
    # The PASETO is validated against current database roles.
    # Register returned a unique email; find it from the user API.
    status, issuer_user = request(
        "GET", f"/iam/users/{issuer_id}", token=admin_token
    )
    expect("Admin retrieves issuer", 200, status)

    # Re-authenticate using the same test-only registration password.
    issuer_token = login(
        issuer_user["email"],
        "RestCi-Only-2026-Strong!"
    )

    content = base64.b64encode(
        b"EduSecure isolated REST authorization test"
    ).decode()

    document_payload = {
        "filename": "rest-ci.pdf",
        "contentBase64": content
    }

    status, _ = request(
        "POST", "/documents",
        document_payload, token=student_token
    )
    expect("STUDENT cannot issue", 403, status)

    status, created = request(
        "POST", "/documents",
        document_payload, token=issuer_token
    )
    expect("ISSUER can issue", 201, status)

    document_id = created["id"]
    verification = {
        "documentId": document_id,
        "contentBase64": content
    }

    status, own = request(
        "POST", "/documents/verify",
        verification, token=issuer_token
    )
    expect("Issuer verifies own document", 200, status)
    assert own.get("valid") is True

    status, _ = request(
        "POST", "/documents/verify",
        verification, token=other_token
    )
    expect("Other user cannot discover document", 404, status)

    status, admin_verification = request(
        "POST", "/documents/verify",
        verification, token=admin_token
    )
    expect("ADMIN verifies document", 200, status)
    assert admin_verification.get("valid") is True

    print("REST_SECURITY_WILDFLY_PASS")


if __name__ == "__main__":
    main()
