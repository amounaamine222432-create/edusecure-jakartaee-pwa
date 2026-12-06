import argparse
import hashlib
import zipfile
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("war", type=Path)
args = parser.parse_args()

source = Path("frontend/pwa")

expected = {
    p.relative_to(source).as_posix(): p
    for p in source.rglob("*")
    if p.is_file()
}

required = {
    "index.html",
    "manifest.json",
    "register-sw.js",
    "service-worker.js",
    "icons/icon-192.png",
    "icons/icon-512.png",
}

assert required <= expected.keys()

with zipfile.ZipFile(args.war) as war:
    entries = [
        item.filename
        for item in war.infolist()
        if not item.is_dir()
    ]

    assert len(entries) == len(set(entries)), "Duplicate WAR entries"

    public = {
        name for name in entries
        if not name.startswith(("META-INF/", "WEB-INF/"))
    }

    assert public == set(expected), (
        "Unexpected or missing public WAR resources"
    )

    for name, path in sorted(expected.items()):
        actual = war.read(name)
        original = path.read_bytes()

        assert actual == original, f"Content mismatch: {name}"

        digest = hashlib.sha256(actual).hexdigest()

        print(f"PWA_RESOURCE_INTEGRITY_PASS: {name} {digest}")

    for name in (
        "WEB-INF/web.xml",
        "WEB-INF/jboss-web.xml",
    ):
        assert name in entries
        print(f"PWA_DESCRIPTOR_PASS: {name}")

    assert not any(
        name.startswith(("WEB-INF/lib/", "WEB-INF/classes/"))
        for name in entries
    ), "Unexpected application code in static PWA WAR"

print(f"PWA_RESOURCES_VERIFIED={len(expected)}")
print("PWA_WAR_INTEGRITY_SUCCESS")
