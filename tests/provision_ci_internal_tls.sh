#!/usr/bin/env bash
set -euo pipefail

umask 077

: "${INTERNAL_TLS_DIRECTORY:?required}"

DIR="$INTERNAL_TLS_DIRECTORY"

mkdir -m 700 "$DIR"

WORK=$(mktemp -d)

trap 'rm -rf -- "$WORK"' EXIT

mkdir -m 700 "$DIR/api" "$DIR/iam"

# Generate an isolated CI certificate authority.
openssl genpkey \
    -algorithm EC \
    -pkeyopt ec_paramgen_curve:P-256 \
    -out "$WORK/ca.key"

openssl req -new -x509 \
    -key "$WORK/ca.key" \
    -sha256 \
    -days 30 \
    -subj "/CN=EduSecure Internal CI CA" \
    -addext "basicConstraints=critical,CA:TRUE,pathlen:0" \
    -addext "keyUsage=critical,keyCertSign,cRLSign" \
    -out "$DIR/api/iam-ca.pem"

echo "INTERNAL_CA_CREATED"

# Generate IAM server key and certificate request.
openssl genpkey \
    -algorithm EC \
    -pkeyopt ec_paramgen_curve:P-256 \
    -out "$WORK/iam.key"

openssl req -new \
    -key "$WORK/iam.key" \
    -subj "/CN=iam" \
    -out "$WORK/iam.csr"

cat > "$WORK/iam.ext" <<'EXT'
basicConstraints=critical,CA:FALSE
keyUsage=critical,digitalSignature
extendedKeyUsage=serverAuth
subjectAltName=DNS:iam
subjectKeyIdentifier=hash
authorityKeyIdentifier=keyid,issuer
EXT

openssl x509 -req \
    -in "$WORK/iam.csr" \
    -CA "$DIR/api/iam-ca.pem" \
    -CAkey "$WORK/ca.key" \
    -CAserial "$WORK/ca.srl" \
    -CAcreateserial \
    -days 7 \
    -sha256 \
    -extfile "$WORK/iam.ext" \
    -out "$DIR/iam/iam-cert.pem"

echo "IAM_SERVER_CERTIFICATE_CREATED"

# Generate a temporary PKCS12 password.
# No password is passed as a command-line argument.
openssl rand -hex 32 |
    tr -d '\n' > "$DIR/iam/keystore-password"

openssl pkcs12 -export \
    -name iam \
    -inkey "$WORK/iam.key" \
    -in "$DIR/iam/iam-cert.pem" \
    -certfile "$DIR/api/iam-ca.pem" \
    -out "$DIR/iam/iam.p12" \
    -passout "file:$DIR/iam/keystore-password"

chmod 600 "$DIR/iam/iam.p12"
chmod 600 "$DIR/iam/keystore-password"
chmod 644 "$DIR/api/iam-ca.pem"
chmod 644 "$DIR/iam/iam-cert.pem"

echo "IAM_PKCS12_KEYSTORE_CREATED"

# Positive certificate validation.
openssl verify \
    -purpose sslserver \
    -verify_hostname iam \
    -CAfile "$DIR/api/iam-ca.pem" \
    "$DIR/iam/iam-cert.pem"

echo "IAM_CERTIFICATE_CHAIN_PASS"
echo "IAM_CERTIFICATE_HOSTNAME_PASS"

# Negative hostname validation.
if openssl verify \
    -verify_hostname wrong-iam \
    -CAfile "$DIR/api/iam-ca.pem" \
    "$DIR/iam/iam-cert.pem" \
    >/dev/null 2>&1
then
    echo "FAIL: incorrect hostname accepted"
    exit 1
fi

echo "WRONG_HOSTNAME_REJECTED"

# Generate a different CA to verify trust isolation.
openssl req -new -x509 \
    -newkey ec \
    -pkeyopt ec_paramgen_curve:P-256 \
    -nodes \
    -days 1 \
    -subj "/CN=Untrusted CI CA" \
    -keyout "$WORK/untrusted.key" \
    -out "$WORK/untrusted.pem" \
    >/dev/null 2>&1

if openssl verify \
    -CAfile "$WORK/untrusted.pem" \
    "$DIR/iam/iam-cert.pem" \
    >/dev/null 2>&1
then
    echo "FAIL: untrusted CA accepted"
    exit 1
fi

echo "UNTRUSTED_CA_REJECTED"

# Verify that the PKCS12 keystore is readable.
keytool -list \
    -storetype PKCS12 \
    -keystore "$DIR/iam/iam.p12" \
    -storepass:file "$DIR/iam/keystore-password" \
    -alias iam \
    >/dev/null

echo "IAM_KEYSTORE_READ_PASS"

# A wrong password must not unlock the keystore.
openssl rand -hex 32 > "$WORK/wrong-password"

if keytool -list \
    -storetype PKCS12 \
    -keystore "$DIR/iam/iam.p12" \
    -storepass:file "$WORK/wrong-password" \
    >/dev/null 2>&1
then
    echo "FAIL: incorrect keystore password accepted"
    exit 1
fi

echo "WRONG_KEYSTORE_PASSWORD_REJECTED"

test "$(stat -c '%a' "$DIR/iam/iam.p12")" = 600
test "$(stat -c '%a' "$DIR/iam/keystore-password")" = 600

test ! -e "$DIR/api/iam.p12"
test ! -e "$DIR/api/keystore-password"

echo "TLS_FILE_ISOLATION_PASS"

echo "INTERNAL_TLS_PROVISIONING_SUCCESS"
