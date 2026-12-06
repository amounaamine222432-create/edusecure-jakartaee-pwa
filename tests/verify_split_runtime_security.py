#!/usr/bin/env python3

import base64
import http.client
import os
import subprocess
import time

from rest_security_wildfly import (
    request, expect, login, register
)

COMPOSE = [
    "docker", "compose",
    "--env-file", os.environ["PROD_RUNTIME_ENV_FILE"],
    "-p", "edusecure-prod-runtime-ci",
    "-f", "deployment/docker/compose.prod-runtime-ci.yaml",
]

assert os.environ.get(
    "EDUSECURE_TEST_REST_BASE"
) == "http://127.0.0.1:18082/api"

assert os.environ.get(
    "EDUSECURE_TEST_REST_HOST"
) == "www.edusecure.tech"


def probe(host, path):

    connection = http.client.HTTPConnection(
        "127.0.0.1", 18082, timeout=10
    )

    try:
        connection.request(
            "GET", path,
            headers={"Host": host}
        )

        response = connection.getresponse()

        response.read()

        return response.status

    finally:
        connection.close()


def wait_iam():

    for _ in range(90):

        try:

            if probe(
                "iam.edusecure.tech",
                "/api/iam/health"
            ) == 200:
                return

        except (OSError, http.client.HTTPException):
            pass

        time.sleep(3)

    raise AssertionError("IAM did not recover")


def main():

    wait_iam()

    print("=== PUBLIC INTERNAL ENDPOINT ISOLATION ===")

    hosts = [
        "edusecure.tech",
        "www.edusecure.tech",
        "api.edusecure.tech",
        "iam.edusecure.tech",
        "localhost",
        "unknown.invalid",
    ]

    paths = [
        "/api/internal/identity",
        "/api/internal/identity/",
        "/api//internal/identity",
        "/api/%69nternal/identity",
        "/api/iam/../internal/identity",
        "/api/internal%2fidentity",
    ]

    count = 0

    for host in hosts:
        for path in paths:

            status = probe(host, path)

            assert status in (400, 403, 404), (
                host, path, status
            )

            count += 1

    print(f"PUBLIC_INTERNAL_ENDPOINT_BLOCKED: {count}/36")

    print("=== CROSS-DOMAIN SERVICE ISOLATION ===")

    expect(
        "IAM route forbidden on API domain",
        404,
        probe(
            "api.edusecure.tech",
            "/api/iam/me"
        )
    )

    expect(
        "Business route forbidden on IAM domain",
        404,
        probe(
            "iam.edusecure.tech",
            "/api/documents"
        )
    )

    print("CROSS_DOMAIN_ISOLATION_PASS")

    print("=== LIVE AUTHORIZATION AND ROLE REVOCATION ===")

    admin = login(
        "admin@rest-ci.invalid",
        os.environ["EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD"]
    )

    issuer_id, _ = register("split-runtime-issuer")

    status, _ = request(
        "PUT",
        f"/iam/users/{issuer_id}/roles",
        {"roles": ["ISSUER"]},
        token=admin
    )

    expect("Grant ISSUER", 200, status)

    status, user = request(
        "GET",
        f"/iam/users/{issuer_id}",
        token=admin
    )

    expect("Retrieve ISSUER", 200, status)

    issuer = login(
        user["email"],
        "RestCi-Only-2026-Strong!"
    )

    content = base64.b64encode(
        b"EduSecure split runtime security test"
    ).decode()

    payload = {
        "filename": "split-runtime-test.pdf",
        "contentBase64": content
    }

    status, created = request(
        "POST",
        "/documents",
        payload,
        token=issuer
    )

    expect("Authorized document emission", 201, status)

    document_id = created["id"]

    status, _ = request(
        "PUT",
        f"/iam/users/{issuer_id}/roles",
        {"roles": ["STUDENT"]},
        token=admin
    )

    expect("Revoke ISSUER", 200, status)

    status, _ = request(
        "POST",
        "/documents",
        payload,
        token=issuer
    )

    expect(
        "Existing token cannot retain revoked role",
        403,
        status
    )

    print("LIVE_ROLE_REVOCATION_PASS")

    status, _ = request(
        "PUT",
        f"/iam/users/{issuer_id}/roles",
        {"roles": ["ISSUER"]},
        token=admin
    )

    expect("Restore ISSUER", 200, status)

    issuer = login(
        user["email"],
        "RestCi-Only-2026-Strong!"
    )

    verification = {
        "documentId": document_id,
        "contentBase64": content
    }

    status, body = request(
        "POST",
        "/documents/verify",
        verification,
        token=issuer
    )

    expect("Verify before IAM outage", 200, status)

    assert body.get("valid") is True

    print("=== IAM OUTAGE FAIL-CLOSED TEST ===")

    try:

        subprocess.run(
            COMPOSE + ["stop", "iam"],
            check=True,
            timeout=60
        )

        status, _ = request(
            "GET", "/health"
        )

        expect(
            "Business API remains available",
            200,
            status
        )

        start = time.monotonic()

        status, _ = request(
            "POST",
            "/documents",
            payload,
            token=issuer
        )

        elapsed = time.monotonic() - start

        assert status in (401, 403, 503), status
        assert elapsed < 10, elapsed

        print("IAM_OUTAGE_DOCUMENT_EMISSION_DENIED")
        print(f"IAM_OUTAGE_RESPONSE_SECONDS={elapsed:.3f}")

        status, _ = request(
            "POST",
            "/documents/verify",
            verification,
            token=issuer
        )

        assert status in (401, 403, 503), status

        print("IAM_OUTAGE_DOCUMENT_VERIFICATION_DENIED")
        print("IAM_OUTAGE_FAIL_CLOSED_PASS")

    finally:

        subprocess.run(
            COMPOSE + ["start", "iam"],
            check=True,
            timeout=60
        )

        wait_iam()

    print("=== IAM RECOVERY AND PERSISTENCE ===")

    fresh_token = login(
        user["email"],
        "RestCi-Only-2026-Strong!"
    )

    status, body = request(
        "POST",
        "/documents/verify",
        verification,
        token=fresh_token
    )

    expect("Verify after IAM recovery", 200, status)

    assert body.get("valid") is True

    print("IAM_ACCOUNT_PERSISTENCE_PASS")
    print("DOCUMENT_PERSISTENCE_AFTER_IAM_RESTART_PASS")
    print("SPLIT_RUNTIME_SECURITY_ACCEPTANCE_PASS")


if __name__ == "__main__":
    main()
