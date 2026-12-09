#!/bin/sh
# Stop on command errors or unset variables.
set -eu

# Create or update the connector configuration; retry failed registration requests.
curl --fail-with-body --silent --show-error --connect-timeout 5 --max-time 30 \
  --retry 10 --retry-delay 2 --retry-all-errors \
  -X PUT -H 'Content-Type: application/json' \
  --data-binary @/configuration/outbox.json \
  http://connect:8083/connectors/listing-outbox/config

# Poll up to 60 times: accepted registration does not guarantee task readiness.
attempt=0
while [ "$attempt" -lt 60 ]; do
  # Status records can lag registration while the worker is rebalancing.
  if status=$(curl --fail --silent --show-error --connect-timeout 5 --max-time 10 \
    http://connect:8083/connectors/listing-outbox/status); then
    case "$status" in
      # Stop immediately if the connector or its task reports a failure.
      *'"state":"FAILED"'*) printf '\nConnector failed: %s\n' "$status" >&2; exit 1 ;;
      # Succeed once the registered task reports RUNNING.
      *'"tasks":[{'*'"state":"RUNNING"'*) printf '\nConnector running: %s\n' "$status"; exit 0 ;;
    esac
  fi
  # Allow startup or rebalancing to progress before the next check.
  attempt=$((attempt + 1))
  sleep 2
done
# Fail initialization if readiness was not reached within the polling limit.
printf '\nConnector did not become ready: %s\n' "$status" >&2
exit 1
