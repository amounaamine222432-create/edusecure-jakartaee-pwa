#!/bin/sh
set -eu

MASTER_FILE=/run/secrets/edusecure-cs-password

if [ ! -f "$MASTER_FILE" ] ||
   [ ! -s "$MASTER_FILE" ] ||
   [ ! -r "$MASTER_FILE" ]; then
    echo "Credential store protection file unavailable" >&2
    exit 2
fi

cat "$MASTER_FILE"
printf '\n'
