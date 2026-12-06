#!/usr/bin/env bash
set -Eeuo pipefail
umask 077

APP_DIR="${APP_DIR:-$HOME/edusecure-prod}"
COMPOSE_PROJECT_NAME="${COMPOSE_PROJECT_NAME:-edusecure-prod}"

HEALTH_BASE="${HEALTH_BASE:-http://127.0.0.1:18080}"

export APP_DIR COMPOSE_PROJECT_NAME

: "${API_IMAGE:?missing API_IMAGE}"
: "${IAM_IMAGE:?missing IAM_IMAGE}"
: "${WEB_IMAGE:?missing WEB_IMAGE}"

: "${EDUSECURE_SPLIT_DEPLOY_APPROVED:?explicit approval required}"

test "$EDUSECURE_SPLIT_DEPLOY_APPROVED" = "YES"

COMPOSE="$APP_DIR/compose.yaml"
NEXT_COMPOSE="$APP_DIR/compose.yaml.next"
ENV_FILE="$APP_DIR/.env"

test -d "$APP_DIR"

exec 9>"$APP_DIR/.deploy.lock"

if ! flock -n 9; then
    echo "Another deployment is running" >&2
    exit 3
fi

for file in "$COMPOSE" "$NEXT_COMPOSE" "$ENV_FILE"; do
    test -f "$file"
    test ! -L "$file"
done

# Initial migration from legacy two-service deployment
# must be handled separately.
if ! grep -q '^IAM_IMAGE=' "$ENV_FILE"; then
    echo "Legacy-to-split migration requires separate approval and procedure" >&2
    exit 4
fi

test -f "$APP_DIR/preflight-split.sh"

bash "$APP_DIR/preflight-split.sh"

NEW_ENV=$(mktemp "$APP_DIR/.env.next.XXXXXXXX")

cleanup() {
    rm -f -- "$NEW_ENV"
}

trap cleanup EXIT

printf 'API_IMAGE=%s\nIAM_IMAGE=%s\nWEB_IMAGE=%s\n' \
    "$API_IMAGE" "$IAM_IMAGE" "$WEB_IMAGE" > "$NEW_ENV"

compose() {

    local file="$1"
    local envfile="$2"

    shift 2

    env -u API_IMAGE -u IAM_IMAGE -u WEB_IMAGE \
        docker compose \
        --project-directory "$APP_DIR" \
        --project-name "$COMPOSE_PROJECT_NAME" \
        --env-file "$envfile" \
        -f "$file" "$@"
}

check_health() {

    local attempt

    for attempt in $(seq 1 36); do

        if curl -fsS --max-time 4 \
            -H 'Host: api.edusecure.tech' \
            "$HEALTH_BASE/api/health" |
            grep -q '"status":"UP"' &&
           curl -fsS --max-time 4 \
            -H 'Host: iam.edusecure.tech' \
            "$HEALTH_BASE/api/iam/health" |
            grep -q '"status":"UP"' &&
           curl -fsS --max-time 4 \
            -H 'Host: www.edusecure.tech' \
            "$HEALTH_BASE/" >/dev/null
        then
            return 0
        fi

        sleep 5

    done

    return 1
}

verify_images() {

    local envfile="$1"
    local service variable expected actual container

    for service in api iam web; do

        variable="${service^^}_IMAGE"

        expected=$(sed -n "s/^${variable}=//p" "$envfile")

        test -n "$expected" || return 1

        container=$(compose "$COMPOSE" "$envfile" ps -q "$service") || return 1

        test -n "$container" || return 1

        test "$(docker inspect             --format '{{.State.Running}}'             "$container")" = true || return 1

        actual=$(docker inspect \
            --format '{{.Image}}' "$container") || return 1

        expected=$(docker image inspect \
            --format '{{.Id}}' "$expected") || return 1

        test "$actual" = "$expected" || return 1

        echo "RUNNING_IMAGE_VERIFIED: $service"

    done
}

echo "=== VERIFY CURRENT RELEASE ==="

compose "$COMPOSE" "$ENV_FILE" config --quiet

verify_images "$ENV_FILE"

check_health

echo "=== VALIDATE CANDIDATE ==="

compose "$NEXT_COMPOSE" "$NEW_ENV" config --quiet

compose "$NEXT_COMPOSE" "$NEW_ENV" pull

mkdir -p "$APP_DIR/backups"

BACKUP_DIR=$(mktemp -d "$APP_DIR/backups/split-XXXXXXXX")

cp -p "$COMPOSE" "$BACKUP_DIR/compose.yaml"
cp -p "$ENV_FILE" "$BACKUP_DIR/.env"

activated=0

rollback() {

    local original_status="${1:-1}"

    trap - ERR
    trap '' INT TERM

    echo "Deployment failed; status=$original_status" >&2

    if [ "$activated" = 1 ]; then

        echo "Restoring previous three-image release..." >&2

        if cp -p "$BACKUP_DIR/compose.yaml" "$COMPOSE" &&
           cp -p "$BACKUP_DIR/.env" "$ENV_FILE" &&
           compose "$COMPOSE" "$ENV_FILE" up -d --no-build &&
           verify_images "$ENV_FILE" &&
           check_health
        then

            echo "THREE_IMAGE_ROLLBACK_SUCCESS"

        else

            echo "ROLLBACK_FAILED_MANUAL_INTERVENTION_REQUIRED" >&2

        fi

    fi

    exit "$original_status"
}

trap 'rollback "$?"' ERR

trap 'rollback 130' INT
trap 'rollback 143' TERM

echo "=== ACTIVATE CANDIDATE ==="

activated=1

mv -f "$NEXT_COMPOSE" "$COMPOSE"
mv -f "$NEW_ENV" "$ENV_FILE"

compose "$COMPOSE" "$ENV_FILE" up -d --no-build

verify_images "$ENV_FILE"

check_health

trap - ERR INT TERM

echo "THREE_IMAGE_DEPLOYMENT_SUCCESS"
