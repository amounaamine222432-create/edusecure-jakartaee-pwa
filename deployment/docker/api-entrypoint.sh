#!/bin/sh
set -eu

if [ -n "${EDUSECURE_USER:-}" ] || [ -n "${EDUSECURE_PASSWORD:-}" ]; then
    if [ -z "${EDUSECURE_USER:-}" ] || [ -z "${EDUSECURE_PASSWORD:-}" ]; then
        echo "EDUSECURE_USER and EDUSECURE_PASSWORD must be provided together." >&2
        exit 1
    fi

    "${JBOSS_HOME}/bin/add-user.sh" \
        -a \
        -u "${EDUSECURE_USER}" \
        -p "${EDUSECURE_PASSWORD}" \
        -g ISSUER \
        --silent
fi

exec "${JBOSS_HOME}/bin/standalone.sh" -b 0.0.0.0

