#!/usr/bin/env bash
set -Eeuo pipefail
umask 077

APP_DIR="${APP_DIR:-$HOME/edusecure-prod}"
HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:18080/api/health}"
COMPOSE_PROJECT_NAME="${COMPOSE_PROJECT_NAME:-edusecure-prod}"
export COMPOSE_PROJECT_NAME
COMPOSE="$APP_DIR/compose.yaml"
NEXT_COMPOSE="$APP_DIR/compose.yaml.next"
ENV_FILE="$APP_DIR/.env"

BACKUP_DIR=""
PREV_COMPOSE=""
PREV_ENV=""
NEW_ENV="$APP_DIR/.env.new"

: "${API_IMAGE:?missing API_IMAGE digest}"
: "${WEB_IMAGE:?missing WEB_IMAGE digest}"

case "$API_IMAGE" in
  ghcr.io/*@sha256:*) ;;
  *) echo "Invalid API image digest" >&2; exit 2 ;;
esac

case "$WEB_IMAGE" in
  ghcr.io/*@sha256:*) ;;
  *) echo "Invalid WEB image digest" >&2; exit 2 ;;
esac

mkdir -p "$APP_DIR"

# Prevent concurrent deployments on the Azure VM.
exec 9>"$APP_DIR/.deploy.lock"

if ! flock -n 9; then
  echo "Another EduSecure deployment is already running." >&2
  exit 3
fi

test -f "$COMPOSE" || {
  echo "Missing active Compose" >&2
  exit 2
}

test -f "$NEXT_COMPOSE" || {
  echo "Missing staged Compose" >&2
  exit 2
}

test -f "$ENV_FILE" || {
  echo "Missing previous release environment" >&2
  exit 2
}

cd "$APP_DIR"

check_health() {
  for attempt in $(seq 1 36); do
    if curl -fsS --max-time 3 \
      "$HEALTH_URL" \
      | grep -q '"status":"UP"'; then
      return 0
    fi
    sleep 5
  done
  return 1
}

activated=0

rollback() {
  local original_status=$?
  trap - ERR

  echo "Deployment failed (exit: $original_status)" >&2

  if [ "$activated" -eq 1 ]; then
    echo "Restoring previous Compose and image references..." >&2

    if cp "$PREV_COMPOSE" "$COMPOSE" \
      && cp "$PREV_ENV" "$ENV_FILE" \
      && docker compose --env-file "$ENV_FILE" \
           -f "$COMPOSE" up -d --no-build \
      && check_health; then
      echo "ROLLBACK_SUCCESS"
    else
      echo "ROLLBACK_FAILED: manual intervention required" >&2
    fi
  else
    echo "Active deployment was not changed." >&2
  fi

  exit "$original_status"
}

trap rollback ERR

printf 'API_IMAGE=%s\nWEB_IMAGE=%s\n' \
  "$API_IMAGE" "$WEB_IMAGE" > "$NEW_ENV"

chmod 600 "$NEW_ENV"

# Fail before changing the active release when secrets have not been provisioned.
# Validate the candidate Elytron configuration before activation.

SECRET_FILE="$APP_DIR/secrets/api-elytron.env"
STORE_FILE="$APP_DIR/secrets/edusecure.cs"
MASTER_FILE="$APP_DIR/secrets/edusecure-cs-password"

for file in "$SECRET_FILE" "$STORE_FILE" "$MASTER_FILE"; do

  if [ ! -f "$file" ] || [ ! -s "$file" ] || [ -L "$file" ]; then
    echo "Required credential file missing or invalid: $(basename "$file")" >&2
    exit 4
  fi

  SECRET_MODE="$(stat -c '%a' "$file")"

  if (( (8#$SECRET_MODE & 8#077) != 0 )); then
    echo "Credential file permissions are too broad." >&2
    exit 4
  fi
done

if [ "$(stat -c '%u' "$SECRET_FILE")" != "$(id -u)" ]; then
  echo "API configuration must belong to the deploy user." >&2
  exit 4
fi

# The production API container runs as UID 1000.
for file in "$STORE_FILE" "$MASTER_FILE"; do
  if [ "$(stat -c '%u' "$file")" != 1000 ]; then
    echo "Credential file must belong to runtime UID 1000." >&2
    exit 4
  fi

  if [ "$(stat -c '%a' "$file")" != 600 ] &&
     [ "$(stat -c '%a' "$file")" != 400 ]; then
    echo "Credential file requires mode 0600 or 0400." >&2
    exit 4
  fi
done

# Non-confidential application configuration.
for name in EDUSECURE_STORAGE EDUSECURE_DB_URL EDUSECURE_DB_USER \
            EDUSECURE_BOOTSTRAP_ADMIN_EMAIL EDUSECURE_PASETO_PUBLIC_KEY \
            EDUSECURE_AUDIT_JDBC_URL EDUSECURE_AUDIT_DB_USER; do

  if ! grep -Eq "^${name}=.+" "$SECRET_FILE"; then
    echo "Missing configured variable: $name" >&2
    exit 4
  fi
done

# Reject legacy plaintext secrets.
for name in EDUSECURE_DB_PASSWORD \
            EDUSECURE_AUDIT_DB_PASSWORD \
            EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD \
            EDUSECURE_PASETO_PRIVATE_KEY \
            EDUSECURE_AUDIT_KEY \
            EDUSECURE_CS_PASSWORD; do

  if grep -Eq "^${name}=" "$SECRET_FILE"; then
    echo "Forbidden plaintext secret: $name" >&2
    exit 4
  fi
done

if ! grep -qx 'EDUSECURE_STORAGE=postgres' "$SECRET_FILE"; then
  echo "Production requires PostgreSQL storage." >&2
  exit 4
fi

echo "Validating candidate Compose..."

docker compose --env-file "$NEW_ENV" \
  -f "$NEXT_COMPOSE" config --quiet

echo "Pulling candidate images..."

docker compose --env-file "$NEW_ENV" \
  -f "$NEXT_COMPOSE" pull

echo "Saving previous release..."

mkdir -p "$APP_DIR/backups"
BACKUP_DIR="$(mktemp -d "$APP_DIR/backups/release-XXXXXXXX")"
PREV_COMPOSE="$BACKUP_DIR/compose.yaml"
PREV_ENV="$BACKUP_DIR/.env"

cp -p "$COMPOSE" "$PREV_COMPOSE"
cp -p "$ENV_FILE" "$PREV_ENV"

echo "Backup created successfully."

echo "Activating new release..."

activated=1

mv -f "$NEXT_COMPOSE" "$COMPOSE"
mv -f "$NEW_ENV" "$ENV_FILE"

docker compose --env-file "$ENV_FILE" \
  -f "$COMPOSE" up -d --no-build

echo "Checking application health..."

if ! check_health; then
  echo "Health check failed" >&2
  false
fi

trap - ERR

echo "DEPLOYMENT_SUCCESS"
