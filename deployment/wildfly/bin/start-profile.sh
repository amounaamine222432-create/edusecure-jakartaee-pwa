#!/bin/sh

set -eu

if [ "$#" -ne 1 ]; then
    echo "Usage: start-profile.sh dev|prod" >&2
    exit 2
fi

PROFILE="$1"

case "$PROFILE" in
    dev|prod) ;;
    *)
        echo "Unsupported environment" >&2
        exit 2
        ;;
esac

: "${JBOSS_HOME:?JBOSS_HOME is required}"

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)

PROPERTIES="$ROOT/$PROFILE/edusecure-$PROFILE.properties"

VALIDATOR="$ROOT/bin/validate-properties.py"

test -f "$PROPERTIES"
test ! -L "$PROPERTIES"
test -r "$PROPERTIES"

python3 "$VALIDATOR" "$PROPERTIES" "$PROFILE"

if [ "$PROFILE" = prod ]; then

    if [ "${EDUSECURE_SECRET_MODE:-}" != elytron ]; then
        echo "Production requires Elytron" >&2
        exit 2
    fi

    if [ "${EDUSECURE_STORAGE:-postgres}" != postgres ]; then
        echo "Production requires PostgreSQL" >&2
        exit 2
    fi

fi

echo "STARTING_WILDFLY_PROFILE=$PROFILE"

exec "$JBOSS_HOME/bin/standalone.sh" \
    -b 0.0.0.0 \
    -P "$PROPERTIES"
