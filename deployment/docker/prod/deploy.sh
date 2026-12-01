#!/usr/bin/env bash
set -Eeuo pipefail
umask 077
APP_DIR="$HOME/edusecure-prod"
COMPOSE="$APP_DIR/compose.yaml"
ENV_FILE="$APP_DIR/.env"
: "${API_IMAGE:?missing API_IMAGE digest}"
: "${WEB_IMAGE:?missing WEB_IMAGE digest}"
case "$API_IMAGE" in ghcr.io/*@sha256:*) ;; *) echo 'API_IMAGE must be a GHCR digest' >&2; exit 2;; esac
case "$WEB_IMAGE" in ghcr.io/*@sha256:*) ;; *) echo 'WEB_IMAGE must be a GHCR digest' >&2; exit 2;; esac
mkdir -p "$APP_DIR"
test -f "$COMPOSE" || { echo 'Missing compose.yaml' >&2; exit 2; }
if [ -f "$ENV_FILE" ]; then cp "$ENV_FILE" "$ENV_FILE.prev"; fi
printf 'API_IMAGE=%s\nWEB_IMAGE=%s\n' "$API_IMAGE" "$WEB_IMAGE" > "$ENV_FILE.new"
chmod 600 "$ENV_FILE.new"
mv -f "$ENV_FILE.new" "$ENV_FILE"
cd "$APP_DIR"
rollback() {
  echo 'Deployment failed. Restoring previous release...' >&2
  if [ -f "$ENV_FILE.prev" ]; then
    cp "$ENV_FILE.prev" "$ENV_FILE"
    docker compose --env-file "$ENV_FILE" -f "$COMPOSE" up -d --no-build || true
  else
    echo 'No previous release: manual intervention required.' >&2
  fi
}
trap rollback ERR
# Pull the verified immutable images. Requires GHCR read access on the VM.
docker compose --env-file "$ENV_FILE" -f "$COMPOSE" pull
docker compose --env-file "$ENV_FILE" -f "$COMPOSE" up -d --no-build
healthy=0
for attempt in $(seq 1 36); do
  if curl -fsS --max-time 3 http://127.0.0.1:18080/api/health | grep -q '"status":"UP"'; then healthy=1; break; fi
  sleep 5
done
if [ "$healthy" != 1 ]; then echo 'Health check failed' >&2; false; fi
trap - ERR
echo 'Azure Docker deployment healthy.'
