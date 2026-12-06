#!/usr/bin/env python3

from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]

VALIDATOR = (
    ROOT / "deployment/wildfly/bin/validate-properties.py"
)

PROD = (
    ROOT / "deployment/wildfly/prod/edusecure-prod.properties"
).read_text()

DEV = (
    ROOT / "deployment/wildfly/dev/edusecure-dev.properties"
).read_text()

cases = [
    ("valid-dev", DEV, "dev", 0),
    ("valid-prod", PROD, "prod", 0),

    ("dev-profile-in-prod", DEV, "prod", 2),

    (
        "plaintext-secret-mode",
        PROD.replace(
            "edusecure.secret.mode=elytron",
            "edusecure.secret.mode=env"
        ),
        "prod", 2
    ),

    (
        "memory-storage",
        PROD.replace(
            "edusecure.storage=postgres",
            "edusecure.storage=memory"
        ),
        "prod", 2
    ),

    (
        "tls-downgrade",
        PROD.replace(
            "edusecure.tls.protocol=TLSv1.3",
            "edusecure.tls.protocol=TLSv1.2"
        ),
        "prod", 2
    ),

    (
        "plaintext-iam",
        PROD.replace(
            "https://iam:8443",
            "http://iam:8080"
        ),
        "prod", 2
    ),

    (
        "duplicate-property",
        PROD + "\nedusecure.storage=memory\n",
        "prod", 2
    ),

    (
        "missing-environment",
        PROD.replace(
            "edusecure.environment=prod\n", ""
        ),
        "prod", 2
    ),

    (
        "password-in-properties",
        PROD + "\ndb.password=test-only\n",
        "prod", 2
    ),

    (
        "private-key-in-properties",
        PROD + "\napi.private.key=test-only\n",
        "prod", 2
    ),

    (
        "unknown-runtime-setting",
        PROD + "\nedusecure.unknown=test\n",
        "prod", 2
    ),

    (
        "invalid-production-domain",
        PROD.replace(
            "api.edusecure.tech",
            "api.example.invalid"
        ),
        "prod", 2
    ),

    (
        "unsafe-iam-port",
        PROD.replace(
            "edusecure.iam.https.port=8443",
            "edusecure.iam.https.port=8080"
        ),
        "prod", 2
    ),

    (
        "runtime-cache-policy",
        PROD.replace(
            "edusecure.pwa.cache.policy=static-only",
            "edusecure.pwa.cache.policy=cache-all"
        ),
        "prod", 2
    ),

    ("unsupported-environment", PROD, "test", 2),
]

with tempfile.TemporaryDirectory() as directory:

    p = Path(directory) / "test.properties"

    for name, content, environment, expected in cases:

        p.write_text(content)

        result = subprocess.run(
            [
                sys.executable,
                str(VALIDATOR),
                str(p),
                environment,
            ],
            capture_output=True,
            text=True
        )

        assert result.returncode == expected, (
            name,
            result.returncode,
            result.stdout,
            result.stderr,
        )

        print("CONFIGURATION_TEST_PASS:", name)

print(
    f"ENVIRONMENT_CONFIGURATION_TESTS_PASS:"
    f" {len(cases)}/{len(cases)}"
)
