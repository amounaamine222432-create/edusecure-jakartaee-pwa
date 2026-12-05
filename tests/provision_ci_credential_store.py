import os
import secrets
import subprocess
from pathlib import Path

os.umask(0o077)

source = Path(os.environ["PROD_RUNTIME_ENV_FILE"])
directory = source.parent / "edusecure-elytron-ci"

directory.mkdir(mode=0o700, exist_ok=False)

values = {}

for line in source.read_text().splitlines():
    name, separator, value = line.partition("=")
    if separator:
        values[name] = value

aliases = {
    "audit-db-password": "EDUSECURE_AUDIT_DB_PASSWORD",
    "iam-db-password": "EDUSECURE_DB_PASSWORD",
    "paseto-private-key": "EDUSECURE_PASETO_PRIVATE_KEY",
    "audit-hmac-key": "EDUSECURE_AUDIT_KEY",
    "bootstrap-admin-password": "EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD",
}

public_names = (
    "EDUSECURE_STORAGE",
    "EDUSECURE_DB_URL",
    "EDUSECURE_DB_USER",
    "EDUSECURE_AUDIT_JDBC_URL",
    "EDUSECURE_AUDIT_DB_USER",
    "EDUSECURE_BOOTSTRAP_ADMIN_EMAIL",
    "EDUSECURE_PASETO_PUBLIC_KEY",
)

for name in (*aliases.values(), *public_names):
    if not values.get(name):
        raise RuntimeError(f"Missing CI configuration: {name}")

master = secrets.token_hex(32)

master_file = directory / "edusecure-cs-password"
store_file = directory / "edusecure.cs"
api_file = directory / "api-elytron.env"

master_file.write_text(master)

api_file.write_text(
    "".join(f"{name}={values[name]}\n" for name in public_names)
)

command = [
    "docker", "run", "--rm", "-i",
    "--network", "none",
    "--user", f"{os.getuid()}:{os.getgid()}",
    "--cap-drop", "ALL",
    "--security-opt", "no-new-privileges:true",
    "--env", "HOME=/tmp",
    "--mount", f"type=bind,src={directory},dst=/lab",
    "--entrypoint",
    "/opt/jboss/wildfly/bin/elytron-tool.sh",
    "edusecure-prod-runtime-ci:test",
    "credential-store",
    "--location", "/lab/edusecure.cs",
]

def execute(arguments, responses):
    result = subprocess.run(
        command + arguments,
        input="\n".join(responses) + "\n",
        text=True,
        capture_output=True,
        timeout=90,
    )

    if result.returncode != 0:
        raise RuntimeError("Elytron CI provisioning failed")

execute(["--create"], [master, master])

for alias, name in aliases.items():
    value = values[name]

    execute(["--add", alias], [master, value, value])

    print(f"CI_ALIAS_CREATED: {alias}")

if not store_file.is_file() or store_file.stat().st_size == 0:
    raise RuntimeError("Credential Store creation failed")

for file in (store_file, master_file, api_file):
    file.chmod(0o600)

# Match the production container's runtime UID.
subprocess.run(
    ["sudo", "chown", "1000:0", str(store_file), str(master_file)],
    check=True,
)

with open(os.environ["GITHUB_ENV"], "a") as output:
    output.write(f"PROD_RUNTIME_API_ENV_FILE={api_file}\n")
    output.write(f"PROD_RUNTIME_CS_FILE={store_file}\n")
    output.write(f"PROD_RUNTIME_CS_MASTER_FILE={master_file}\n")

print("CI_CREDENTIAL_STORE_PROVISIONING_SUCCESS")
