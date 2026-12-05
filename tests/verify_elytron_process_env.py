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

    if tr '\000' '\n' < "$proc/environ" |
        grep -Eq '^(EDUSECURE_CS_PASSWORD|EDUSECURE_DB_PASSWORD|EDUSECURE_AUDIT_DB_PASSWORD|EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD|EDUSECURE_PASETO_PRIVATE_KEY|EDUSECURE_AUDIT_KEY)='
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

echo "JAVA_PROCESS_SECRET_ENVIRONMENT_PASS"
'''

subprocess.run(
    compose + ["exec", "-T", "api", "sh", "-c", check],
    check=True,
    timeout=30,
)

print("ELYTRON_PROCESS_HARDENING_PASS")
