import socket
import ssl
import time

HOST = "127.0.0.1"
PORT = 18443


def handshake(version):
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)

    # CI-only: WildFly uses a temporary self-signed certificate.
    context.check_hostname = False
    context.verify_mode = ssl.CERT_NONE

    context.minimum_version = version
    context.maximum_version = version

    with socket.create_connection((HOST, PORT), timeout=5) as sock:
        with context.wrap_socket(
            sock, server_hostname="localhost"
        ) as tls:
            return tls.version(), tls.cipher()[0]


print("=== WILDFLY TLS 1.3 ===")

deadline = time.monotonic() + 120

while True:
    try:
        protocol, cipher = handshake(ssl.TLSVersion.TLSv1_3)
        break
    except OSError:
        if time.monotonic() >= deadline:
            raise
        time.sleep(3)

assert protocol == "TLSv1.3", protocol

allowed = {
    "TLS_AES_256_GCM_SHA384",
    "TLS_AES_128_GCM_SHA256",
    "TLS_CHACHA20_POLY1305_SHA256",
}

assert cipher in allowed, cipher

print("PROTOCOL:", protocol)
print("CIPHER:", cipher)
print("WILDFLY_TLS13_PASS")

print("=== WILDFLY TLS 1.2 REJECTION ===")

try:
    handshake(ssl.TLSVersion.TLSv1_2)
except ssl.SSLError as exc:
    if exc.reason != "TLSV1_ALERT_PROTOCOL_VERSION":
        raise AssertionError(
            f"Unexpected TLS error: {exc.reason}"
        ) from exc

    print("EXPECTED_ERROR:", exc.reason)
    print("WILDFLY_TLS12_REJECTED")
else:
    raise AssertionError("TLS 1.2 was unexpectedly accepted")

print("WILDFLY_TLS_STRICT_SUCCESS")
