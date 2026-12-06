import os
import subprocess
import zipfile
from pathlib import Path

os.umask(0o077)

directory = Path(os.environ["CI_AUDITOR_CHECKPOINT_DIRECTORY"])
store = Path(os.environ["CI_AUDITOR_CS_FILE"])
master = Path(os.environ["CI_AUDITOR_MASTER_FILE"])

war = Path(
    "artifacts/api/edusecure-api-1.0.0-SNAPSHOT.war"
)

assert war.is_file()
assert store.is_file()
assert master.is_file()

runtime = directory / "runtime"
runtime.mkdir(mode=0o700)

with zipfile.ZipFile(war) as archive:
    for name in archive.namelist():
        if name.startswith(("WEB-INF/classes/", "WEB-INF/lib/")):
            archive.extract(name, runtime)

trusted = directory / "genesis-checkpoint"
checkpoint = directory / "checkpoint-next"

# Genesis is permitted here only because this is a fresh CI database.
trusted.write_text("0 " + "0" * 64 + "\n")

compose = [
    "docker", "compose",
    "-p", "edusecure-prod-runtime-ci",
    "-f", "deployment/docker/compose.prod-runtime-ci.yaml",
]

db_id = subprocess.check_output(
    compose + ["ps", "-q", "db"],
    text=True,
).strip()

assert db_id

network = "edusecure-prod-runtime-ci_default"

command = [
    "docker", "run", "--rm",
    "--network", network,
    "--user", f"{os.getuid()}:{os.getgid()}",
    "--memory", "512m",
    "--cpus", "1",
    "--cap-drop", "ALL",
    "--security-opt", "no-new-privileges:true",
    "--env", "HOME=/tmp",
    "--env", "EDUSECURE_SECRET_MODE=elytron",
    "--env", "EDUSECURE_AUDIT_JDBC_URL=jdbc:postgresql://db:5432/edusecure",
    "--env", "EDUSECURE_AUDIT_DB_USER=edusecure_auditor",
    "--mount", f"type=bind,src={runtime},dst=/runtime,readonly",
    "--mount", f"type=bind,src={store},dst=/run/secrets/edusecure.cs,readonly",
    "--mount", f"type=bind,src={master},dst=/run/secrets/edusecure-cs-password,readonly",
    "--mount", f"type=bind,src={directory},dst=/checkpoints",
    "--entrypoint", "java",
    "edusecure-prod-runtime-ci:test",
    "-cp", "/runtime/WEB-INF/classes:/runtime/WEB-INF/lib/*",
    "tn.supcom.edusecure.persistence.AuditCheckpointCli",
]

subprocess.run(
    command + [
        "/checkpoints/genesis-checkpoint",
        "/checkpoints/checkpoint-next",
    ],
    check=True,
    timeout=90,
)

assert checkpoint.is_file()

sequence, digest = checkpoint.read_text().strip().split()

assert int(sequence) > 0
assert len(digest) == 64
assert all(c in "0123456789abcdef" for c in digest)

print("AUDITOR_JDBC_AUTHENTICATION_PASS")
print("AUDITOR_HMAC_VERIFICATION_PASS")
print("AUDITOR_CHECKPOINT_CREATION_PASS")
print(f"CHECKPOINT_SEQUENCE={sequence}")

# Alter one already-checkpointed event in the disposable database.
subprocess.run(
    compose + [
        "exec", "-T", "db",
        "psql", "-X", "-U", "postgres",
        "-d", "edusecure",
        "-v", "ON_ERROR_STOP=1",
        "-c",
        "UPDATE edusecure.audit_event "
        "SET action = CASE WHEN action = 'LOGIN' "
        "THEN 'LOGOUT' ELSE 'LOGIN' END "
        "WHERE ctid = (SELECT ctid "
        "FROM edusecure.audit_event LIMIT 1);",
    ],
    check=True,
)

rejected = subprocess.run(
    command + [
        "/checkpoints/checkpoint-next",
        "/checkpoints/checkpoint-rejected",
    ],
    capture_output=True,
    text=True,
    timeout=90,
)

assert rejected.returncode != 0, "Tampered chain accepted"

assert "java.lang.IllegalStateException: Audit integrity check failed" in rejected.stderr, (
    "Unexpected failure: audit integrity rejection not demonstrated"
)

assert not (directory / "checkpoint-rejected").exists()

print("AUDIT_INTEGRITY_EXCEPTION_VERIFIED")

print("TAMPERED_AUDIT_CHAIN_REJECTED")
print("INDEPENDENT_AUDIT_CHECKPOINT_E2E_PASS")
