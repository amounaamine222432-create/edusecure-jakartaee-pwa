#!/usr/bin/env python3

import re
import sys
from pathlib import Path


REQUIRED = {
    "edusecure.environment",
    "edusecure.api.host",
    "edusecure.iam.host",
    "edusecure.pwa.host",
    "edusecure.wildfly.bind",
    "edusecure.api.http.port",
    "edusecure.iam.https.port",
    "edusecure.iam.internal.url",
    "edusecure.tls.protocol",
    "edusecure.storage",
    "edusecure.secret.mode",
    "edusecure.pwa.cache.policy",
}


def validate(path, expected):

    if expected not in {"dev", "prod"}:
        raise ValueError("Unsupported environment")

    values = {}

    for number, raw in enumerate(
        Path(path).read_text().splitlines(), 1
    ):

        line = raw.strip()

        if not line or line.startswith(("#", "!")):
            continue

        if "=" not in line:
            raise ValueError(
                f"Invalid property syntax at line {number}"
            )

        key, value = (
            item.strip()
            for item in line.split("=", 1)
        )

        if not re.fullmatch(
            r"[A-Za-z0-9._-]+", key
        ):
            raise ValueError("Invalid property name")

        if key in values:
            raise ValueError(
                f"Duplicate property: {key}"
            )

        if re.search(
            r"password|private[._-]?key|token|credential|secret",
            key,
            re.I
        ) and key != "edusecure.secret.mode":
            raise ValueError(
                f"Forbidden confidential property: {key}"
            )

        if not value:
            raise ValueError(
                f"Empty property: {key}"
            )

        values[key] = value

    missing = REQUIRED - values.keys()

    if missing:
        raise ValueError(
            "Missing required properties: "
            + ", ".join(sorted(missing))
        )

    unknown = {
        key for key in values
        if key.startswith("edusecure.")
        and key not in REQUIRED
    }

    if unknown:
        raise ValueError(
            "Unknown runtime property"
        )

    policies = {
        "edusecure.environment": expected,
        "edusecure.storage": "postgres",
        "edusecure.tls.protocol": "TLSv1.3",
        "edusecure.wildfly.bind": "0.0.0.0",
        "edusecure.api.http.port": "8080",
        "edusecure.iam.https.port": "8443",
        "edusecure.iam.internal.url":
            "https://iam:8443/api/internal/identity",
        "edusecure.pwa.cache.policy": "static-only",
        "edusecure.secret.mode":
            "elytron" if expected == "prod" else "env",
    }

    domain = (
        "edusecure.tech"
        if expected == "prod"
        else "edusecure.local"
    )

    policies["edusecure.api.host"] = "api." + domain

    policies["edusecure.iam.host"] = "iam." + domain

    policies["edusecure.pwa.host"] = (
        "www." if expected == "prod" else "app."
    ) + domain

    for key, expected_value in policies.items():

        if values[key] != expected_value:

            raise ValueError(
                f"Configuration policy violation: {key}"
            )

    return values


if __name__ == "__main__":

    if len(sys.argv) != 3:
        sys.exit(
            "Usage: validate-properties.py FILE dev|prod"
        )

    try:

        validate(sys.argv[1], sys.argv[2])

    except (ValueError, OSError) as error:

        print(
            f"CONFIGURATION_REJECTED: {error}",
            file=sys.stderr
        )

        sys.exit(2)

    print(
        f"CONFIGURATION_VALID: {sys.argv[2]}"
    )
