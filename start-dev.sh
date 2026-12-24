#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

BACKEND_PID=""
FRONTEND_PID=""

cleanup() {
    trap - EXIT INT TERM

    echo ""
    echo "Stopping BookedMR..."

    for pid in "$FRONTEND_PID" "$BACKEND_PID"; do
        if [[ -n "$pid" ]]; then
            kill -TERM -- "-$pid" 2>/dev/null || true
        fi
    done

    wait 2>/dev/null || true
}

trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

echo "Starting BookedMR Development Environment..."

setsid "$ROOT/start-backend.sh" &
BACKEND_PID=$!

echo "Waiting for Backend..."

READY=false

for ((i=0; i<120; i++)); do
    if ! kill -0 "$BACKEND_PID" 2>/dev/null; then
        echo "ERROR: Backend stopped unexpectedly." >&2
        exit 1
    fi

    if curl -fsS --max-time 2 \
        http://127.0.0.1:8080/api/health >/dev/null 2>&1
    then
        READY=true
        break
    fi

    sleep 1
done

if [[ "$READY" != true ]]; then
    echo "ERROR: Backend startup timed out." >&2
    exit 1
fi

echo "Backend is ready."

setsid "$ROOT/start-frontend.sh" &
FRONTEND_PID=$!

echo "Frontend starting at https://localhost:4200"
echo "Press Ctrl+C to stop both services."

wait -n "$BACKEND_PID" "$FRONTEND_PID"
