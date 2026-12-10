#!/usr/bin/env bash
# Stop on errors, unset variables, and failed pipelines.
set -euo pipefail

# Resolve project files relative to this script.
cd "$(dirname "$0")"

# Define a function that prints green progress messages.
log() { printf '\n\033[32m[local] %s\033[0m\n' "$*"; }

app_pid=""
# Define a function that stops the launched Gradle process and waits for it to exit.
cleanup() {
  if [[ -n "$app_pid" ]]; then
    kill "$app_pid" 2>/dev/null || true
    wait "$app_pid" 2>/dev/null || true
  fi
}
# Run cleanup on exit; turn interrupts and termination requests into exits.
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
# Report command failures with log locations.
trap 'log "Startup or application failed. Check build/local/application.log and docker compose logs."' ERR

# Exit if an application already responds at the configured address.
url="http://localhost:${SERVER_PORT:-8080}"
if curl --silent --fail --max-time 2 "$url/openapi.yml" >/dev/null 2>&1; then
  log "An application is already running at $url. Stop it before running this script."
  exit 1
fi

# Pause outbox delivery until application migrations finish.
log "Stopping existing outbox delivery before database migrations..."
docker compose stop connect

# Start infrastructure and wait for initialization to succeed.
log "Starting PostgreSQL..."
docker compose up -d --wait postgres
log "Starting Kafka and Elasticsearch and initializing them..."
docker compose up -d kafka-init elasticsearch-init
docker compose wait kafka-init elasticsearch-init

# Launch the application in the background and capture its logs.
mkdir -p build/local
log "Starting the application. Logs: build/local/application.log"
./gradlew bootRun >build/local/application.log 2>&1 &
app_pid=$!

# Poll for HTTP readiness while checking that the launched process is alive.
ready=false
for ((attempt = 0; attempt < 180; attempt++)); do
  if ! kill -0 "$app_pid" 2>/dev/null; then
    log "Application exited before startup completed."
    tail -n 20 build/local/application.log
    exit 1
  fi
  if curl --silent --fail --max-time 2 "$url/openapi.yml" >/dev/null 2>&1; then
    ready=true
    break
  fi
  sleep 1
done
# Exit if the application never became ready.
if [[ "$ready" != true ]]; then
  log "Application did not become ready. Check build/local/application.log."
  exit 1
fi

# Start outbox delivery after the application is ready.
log "Application is running. Starting outbox delivery..."
docker compose up -d connect-init
docker compose wait connect-init
# Show access details and keep the script attached to the application.
log "The system is running at $url. Swagger UI: $url/swagger-ui.html"
log "Press Ctrl+C to stop the application. Docker services remain running."
wait "$app_pid"
