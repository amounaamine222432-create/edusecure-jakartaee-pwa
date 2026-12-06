import subprocess

compose = [
    "docker", "compose",
    "-p", "edusecure-prod-runtime-ci",
    "-f", "deployment/docker/compose.prod-runtime-ci.yaml",
]

check = r'''
set -eu

found=0

for proc in /proc/[0-9]*; do

    [ -r "$proc/comm" ] || continue
    [ "$(cat "$proc/comm")" = java ] || continue

    found=1

    if [ ! -r "$proc/environ" ]; then
        echo "FAIL: Java environment not readable"
        exit 1
    fi

    if ! environment=$(tr '\000' '\n' < "$proc/environ"); then
        echo "FAIL: Cannot inspect Java environment"
        exit 1
    fi

    if printf '%s\n' "$environment" |
        grep -Eq '^(EDUSECURE_CS_PASSWORD|EDUSECURE_DB_PASSWORD|EDUSECURE_AUDIT_DB_PASSWORD|EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD|EDUSECURE_PASETO_PRIVATE_KEY|EDUSECURE_AUDIT_KEY|EDUSECURE_IAM_SERVICE_TOKEN|CI_AUDITOR_DB_PASSWORD|EDUSECURE_IAM_TLS_KEYSTORE_PASSWORD)='
    then
        echo "FAIL: plaintext secret variable detected"
        exit 1
    fi

done

if [ "$found" -ne 1 ]; then
    echo "FAIL: Java process not found"
    exit 1
fi

test "$(stat -c '%u:%g:%a' /opt/jboss/read-cs-master.sh)" = "0:0:555"

for file in /run/secrets/edusecure.cs \
            /run/secrets/edusecure-cs-password; do

    test -f "$file"
    test -r "$file"
    test -s "$file"
    test ! -w "$file"
    test "$(stat -c '%a' "$file")" = "600"
    test "$(stat -c '%u:%g' "$file")" = "1000:0"

done

echo "CREDENTIAL_FILES_PERMISSIONS_PASS"

echo "JAVA_PROCESS_SECRET_ENVIRONMENT_PASS"
'''

for service in ("api", "iam"):
    subprocess.run(
        compose + ["exec", "-T", service, "sh", "-c", check],
        check=True,
        timeout=30,
    )

    print(f"JAVA_SECRET_ENVIRONMENT_PASS: {service}")

print("ELYTRON_PROCESS_HARDENING_PASS")
