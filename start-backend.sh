#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
SECURITY="$HOME/BookedMR-security"

cd "$ROOT/backend"

for file in \
    ".env" \
    "$SECURITY/jwt-dev.key" \
    "$SECURITY/password-blocklist.txt"
do
    if [[ ! -s "$file" ]]; then
        echo "ERROR: Required file missing: $file" >&2
        exit 1
    fi
done

if ! pg_isready -h 127.0.0.1 -p 5432 >/dev/null; then
    echo "ERROR: PostgreSQL is not ready." >&2
    exit 1
fi

export BOOKEDMR_SECURITY_JWT_KEY="$(<"$SECURITY/jwt-dev.key")"
export BOOKEDMR_SECURITY_PASSWORD_BLOCKLIST="$SECURITY/password-blocklist.txt"
export BOOKEDMR_SECURITY_EMAIL_ALLOWED_DOMAINS="bookedmr.example"

echo "Starting BookedMR Backend..."
echo "URL: http://127.0.0.1:8080"

exec ./mvnw spring-boot:run \
    -Dspring-boot.run.arguments=--server.address=127.0.0.1
