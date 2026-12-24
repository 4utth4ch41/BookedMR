#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
SECURITY="$HOME/BookedMR-security"

for file in \
    "$SECURITY/ssl/localhost.pem" \
    "$SECURITY/ssl/localhost-key.pem"
do
    if [[ ! -s "$file" ]]; then
        echo "ERROR: Required file missing: $file" >&2
        exit 1
    fi
done

cd "$ROOT/frontend"

if [[ ! -x node_modules/.bin/ng ]]; then
    echo "ERROR: Run npm ci in frontend first." >&2
    exit 1
fi

echo "Starting BookedMR Frontend..."
echo "URL: https://localhost:4200"

exec npm start -- \
    --host localhost \
    --port 4200 \
    --ssl \
    --ssl-cert "$SECURITY/ssl/localhost.pem" \
    --ssl-key "$SECURITY/ssl/localhost-key.pem" \
    --proxy-config proxy.conf.json
