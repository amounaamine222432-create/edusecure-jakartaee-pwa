import json
import os
import secrets
import subprocess
from pathlib import Path

os.umask(0o077)

root = Path(__file__).resolve().parent.parent

policy = json.loads(
    (root / "deployment/docker/prod/credential-store-policy.json")
    .read_text()
)["stores"]

source = Path(os.environ["PROD_RUNTIME_ENV_FILE"])

directory = source.parent / "edusecure-elytron-ci"

directory.mkdir(mode=0o700, exist_ok=False)

values = {}

for line in source.read_text().splitlines():
    name, separator, value = line.partition("=")

    if separator:
        values[name] = value

values["EDUSECURE_IAM_SERVICE_TOKEN"] = secrets.token_hex(32)
values["CI_AUDITOR_DB_PASSWORD"] = secrets.token_hex(32)

tls_directory = Path(os.environ["INTERNAL_TLS_DIRECTORY"])
tls_password_file = tls_directory / "iam/keystore-password"

values["EDUSECURE_IAM_TLS_KEYSTORE_PASSWORD"] = (
    tls_password_file.read_text().strip()
)



public_names = {
    "api": (
        "EDUSECURE_STORAGE",
        "EDUSECURE_AUDIT_JDBC_URL",
        "EDUSECURE_AUDIT_DB_USER",
        "EDUSECURE_PASETO_PUBLIC_KEY",
    ),
    "iam": (
        "EDUSECURE_DB_URL",
        "EDUSECURE_DB_USER",
        "EDUSECURE_BOOTSTRAP_ADMIN_EMAIL",
        "EDUSECURE_PASETO_PUBLIC_KEY",
    ),
}

for aliases in policy.values():
    for name in aliases.values():
        if not values.get(name):
            raise RuntimeError(
                f"Missing CI configuration: {name}"
            )

for names in public_names.values():
    for name in names:
        if not values.get(name):
            raise RuntimeError(
                f"Missing CI configuration: {name}"
            )

masters = {
    role: secrets.token_hex(32)
    for role in policy
}

assert len(set(masters.values())) == 3

def provision(role, aliases):

    store_dir = directory / role
    store_dir.mkdir(mode=0o700)

    store_file = store_dir / "edusecure.cs"
    master_file = store_dir / "edusecure-cs-password"

    master = masters[role]
    master_file.write_text(master)

    command = [
        "docker", "run", "--rm", "-i",
        "--network", "none",
        "--memory", "512m",
        "--memory-swap", "512m",
        "--cpus", "1",
        "--pids-limit", "128",
        "--user", f"{os.getuid()}:{os.getgid()}",
        "--cap-drop", "ALL",
        "--security-opt", "no-new-privileges:true",
        "--env", "HOME=/tmp",
        "--mount",
        f"type=bind,src={store_dir},dst=/lab",
        "--entrypoint",
        "/opt/jboss/wildfly/bin/elytron-tool.sh",
        os.environ.get(
            "EDUSECURE_ELYTRON_TOOL_IMAGE",
            "edusecure-prod-runtime-ci:test"
        ),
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
            raise RuntimeError(
                f"Elytron provisioning failed: {role}"
            )

    execute(["--create"], [master, master])

    for alias, name in aliases.items():
        value = values[name]

        execute(
            ["--add", alias],
            [master, value, value],
        )

        print(f"CI_ALIAS_CREATED: {role}/{alias}")

    if not store_file.is_file():
        raise RuntimeError(f"Missing store: {role}")

    if store_file.stat().st_size == 0:
        raise RuntimeError(f"Empty store: {role}")

    store_file.chmod(0o600)
    master_file.chmod(0o600)

    if (
        role in ("api", "iam")
        and os.environ.get("EDUSECURE_LAB_NO_SUDO") != "1"
    ):
        subprocess.run(
            [
                "sudo", "chown", "1000:0",
                str(store_file),
                str(master_file),
            ],
            check=True,
        )

    return store_dir, store_file, master_file

exports = {}

for role in ("api", "iam", "auditor"):

    store_dir, store_file, master_file = provision(
        role, policy[role]
    )

    if role in ("api", "iam"):

        env_file = store_dir / f"{role}-elytron.env"

        env_file.write_text(
            "".join(
                f"{name}={values[name]}\n"
                for name in public_names[role]
            )
        )

        env_file.chmod(0o600)

        prefix = f"PROD_RUNTIME_{role.upper()}"

        exports[f"{prefix}_ENV_FILE"] = env_file
        exports[f"{prefix}_CS_FILE"] = store_file
        exports[f"{prefix}_CS_MASTER_FILE"] = master_file

        if role == "api":
            exports["PROD_RUNTIME_CS_FILE"] = store_file
            exports["PROD_RUNTIME_CS_MASTER_FILE"] = master_file

    else:

        db_password_file = store_dir / "db-password"

        db_password_file.write_text(
            values["CI_AUDITOR_DB_PASSWORD"]
        )

        db_password_file.chmod(0o600)

        checkpoint_dir = directory / "checkpoints"
        checkpoint_dir.mkdir(mode=0o700)

        exports["CI_AUDITOR_DIRECTORY"] = store_dir
        exports["CI_AUDITOR_CS_FILE"] = store_file
        exports["CI_AUDITOR_MASTER_FILE"] = master_file
        exports["CI_AUDITOR_DB_PASSWORD_FILE"] = db_password_file
        exports["CI_AUDITOR_CHECKPOINT_DIRECTORY"] = checkpoint_dir

    print(f"CI_INDEPENDENT_STORE_READY: {role}")

with open(os.environ["GITHUB_ENV"], "a") as output:
    for name, path in exports.items():
        output.write(f"{name}={path}\n")

print("CI_DISTINCT_MASTER_PASSWORDS_READY")
print("CI_SPLIT_CREDENTIAL_STORE_PROVISIONING_SUCCESS")
print("CI_CREDENTIAL_STORE_PROVISIONING_SUCCESS")
