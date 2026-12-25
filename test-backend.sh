#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
SECURITY="$HOME/BookedMR-security"

cd "$ROOT/backend"

for file in \
    "$SECURITY/TEST_DB_PASSWORD" \
    "$SECURITY/password-blocklist.txt"
do
    if [[ ! -s "$file" ]]; then
        echo "ERROR: Required file missing: $file" >&2
        exit 1
    fi
done

unset TEST_DB_PASSWORD

export TEST_DB_URL="jdbc:postgresql://127.0.0.1:5432/bookedmr_test_db"
export TEST_DB_USERNAME="bookedmr_test_app"
export BOOKEDMR_SECURITY_PASSWORD_BLOCKLIST="$SECURITY/password-blocklist.txt"

echo "Running Backend Tests..."
echo "Database: bookedmr_test_db"

TEST_PATTERN="${1:-*Test,*Tests,*TestCase,*IT}"

echo "Test selection: $TEST_PATTERN"

exec ./mvnw clean test "-Dtest=$TEST_PATTERN"
