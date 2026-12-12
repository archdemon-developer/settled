#!/usr/bin/env bash
set -euo pipefail

DIR="${1:-.keys}"
KEY="$DIR/settled-system.key"
CRT="$DIR/settled-system.crt"

mkdir -p "$DIR"
chmod 700 "$DIR"

if [[ -f "$KEY" && -f "$CRT" ]]; then
  echo "exists  $KEY"
  exit 0
fi

openssl req -x509 -newkey rsa:2048 -nodes \
  -keyout "$KEY" -out "$CRT" \
  -days 365 -subj "/CN=settled-system"
chmod 600 "$KEY"

echo "created $KEY (private, never commit) and $CRT (public)"