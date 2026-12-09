#!/bin/sh
set -eu

# Never recreate an existing index or silently accept an unrelated HTTP failure.
code=$(curl --silent --show-error --connect-timeout 5 --max-time 30 \
  -o /tmp/index-response.json -w '%{http_code}' \
  -X PUT -H 'Content-Type: application/json' \
  --data-binary @/configuration/listings.json http://elasticsearch:9200/listings-v1)
if [ "$code" = 200 ]; then
  cat /tmp/index-response.json
elif [ "$code" = 400 ] && grep -q '"type":"resource_already_exists_exception"' /tmp/index-response.json; then
  echo 'listings-v1 already exists; preserving mapping and data.'
else
  cat /tmp/index-response.json >&2
  exit 1
fi
