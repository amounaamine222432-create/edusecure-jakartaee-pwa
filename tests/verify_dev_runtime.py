#!/usr/bin/env python3

import http.client
import json
import os
import time

from rest_security_wildfly import main as rest_main


PORT = int(os.environ.get("DEV_WEB_PORT", "18090"))


def probe(host, path):

    connection = http.client.HTTPConnection(
        "127.0.0.1", PORT, timeout=10
    )

    try:

        connection.request(
            "GET",
            path,
            headers={"Host": host}
        )

        response = connection.getresponse()

        return (
            response.status,
            response.read(),
            dict(response.getheaders())
        )

    finally:

        connection.close()


def wait_ready():

    endpoints = [
        ("api.edusecure.local", "/api/health"),
        ("iam.edusecure.local", "/api/iam/health"),
    ]

    for host, path in endpoints:

        for _ in range(90):

            try:

                status, body, _ = probe(host, path)

                if status == 200 and (
                    json.loads(body).get("status") == "UP"
                ):
                    break

            except (
                OSError,
                http.client.HTTPException,
                ValueError
            ):
                pass

            time.sleep(2)

        else:

            raise AssertionError(
                f"DEV readiness failed: {host}"
            )

        print("DEV_SERVICE_READY:", host)


def main():

    wait_ready()

    status, body, headers = probe(
        "app.edusecure.local", "/"
    )

    assert status == 200
    assert b"<html" in body.lower()
    assert "text/html" in headers.get(
        "Content-Type", ""
    )

    print("DEV_PWA_WILDFLY_PASS")

    status, _, _ = probe(
        "app.edusecure.local",
        "/service-worker.js"
    )

    assert status == 200

    print("DEV_SERVICE_WORKER_PASS")

    status, _, _ = probe(
        "api.edusecure.local",
        "/api/iam/me"
    )

    assert status == 404

    status, _, _ = probe(
        "iam.edusecure.local",
        "/api/documents"
    )

    assert status == 404

    print("DEV_CROSS_DOMAIN_ISOLATION_PASS")

    hosts = [
        "edusecure.local",
        "app.edusecure.local",
        "api.edusecure.local",
        "iam.edusecure.local",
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

            status, _, _ = probe(host, path)

            assert status in (400, 403, 404), (
                host, path, status
            )

            count += 1

    print(
        f"DEV_INTERNAL_ENDPOINT_ISOLATION_PASS: "
        f"{count}/36"
    )

    rest_main()

    print("DEV_END_TO_END_ACCEPTANCE_PASS")


if __name__ == "__main__":
    main()
