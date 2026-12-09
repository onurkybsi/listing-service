#!/bin/sh
set -eu

# Tests pass their container-network listener; Compose uses the default.
bootstrap_servers=${1:-kafka:9092}

/opt/kafka/bin/kafka-topics.sh --bootstrap-server "$bootstrap_servers" \
  --create --if-not-exists --topic listing-changed.v1 --partitions 3 --replication-factor 1 \
  --config retention.ms=604800000

# Connect stores its configuration, offsets and task status durably in Kafka.
for topic in connect-configs connect-offsets connect-status; do
  /opt/kafka/bin/kafka-topics.sh --bootstrap-server "$bootstrap_servers" \
    --create --if-not-exists --topic "$topic" --partitions 1 --replication-factor 1 \
    --config cleanup.policy=compact
done
