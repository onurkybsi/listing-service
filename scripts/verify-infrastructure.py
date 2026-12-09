#!/usr/bin/env python3
"""Verify T23-T25 in a disposable Compose project; requires Docker and Python 3."""

import json
import os
from pathlib import Path
import select
import socket
import subprocess
import time
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parents[1]
PROJECT = f"listing-infra-test-{uuid.uuid4().hex[:10]}"
ENV = os.environ.copy()
reservations = []
for variable in ("POSTGRES_PORT", "KAFKA_PORT", "CONNECT_PORT", "ELASTICSEARCH_PORT"):
    reservation = socket.socket()
    reservation.bind(("127.0.0.1", 0))
    ENV[variable] = str(reservation.getsockname()[1])
    reservations.append(reservation)
for reservation in reservations:
    reservation.close()
COMPOSE = ["docker", "compose", "-p", PROJECT, "-f", str(ROOT / "compose.yml")]
TOPIC = "listing-changed.v1"


def compose(*args, check=True, **kwargs):
    return subprocess.run(COMPOSE + list(args), env=ENV, text=True, check=check,
                          capture_output=True, timeout=600, **kwargs)


def wait_for_services(*services):
    # Docker wait also handles jobs that exited before this call; Compose wait can
    # report no containers when all selected initialization jobs already finished.
    containers = compose("ps", "--all", "--quiet", *services).stdout.splitlines()
    assert len(containers) == len(services), (services, containers)
    result = subprocess.run(["docker", "wait", *containers], env=ENV, text=True,
                            check=True, capture_output=True, timeout=600)
    assert result.stdout.splitlines() == ["0"] * len(containers), result.stdout


def sql(statement):
    return compose("exec", "-T", "postgres", "psql", "-U", "listing_service",
                   "-d", "listing_service", "-v", "ON_ERROR_STOP=1", "-qAt",
                   input=statement).stdout.strip()


def kafka(tool, *args, check=True):
    return compose("exec", "-T", "kafka", f"/opt/kafka/bin/{tool}.sh",
                   "--bootstrap-server", "kafka:9092", *args, check=check)


def request(path, body=None, method=None, service="elasticsearch"):
    port = ENV["ELASTICSEARCH_PORT" if service == "elasticsearch" else "CONNECT_PORT"]
    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(f"http://127.0.0.1:{port}{path}", data=data,
                                 headers={"Content-Type": "application/json"}, method=method)
    with urllib.request.urlopen(req, timeout=15) as response:
        return json.load(response)


def eventually(action, predicate, description, timeout=90):
    deadline = time.monotonic() + timeout
    while True:
        result = action()
        if predicate(result):
            return result
        if time.monotonic() >= deadline:
            raise AssertionError(f"Timed out: {description}; last result: {result}")
        time.sleep(1)


def start():
    compose("up", "-d", "connect-init", "elasticsearch-init")
    wait_for_services("connect-init", "elasticsearch-init")
    status = request("/connectors/listing-outbox/status", service="connect")
    assert status["connector"]["state"] == "RUNNING", status
    assert len(status["tasks"]) == 1 and status["tasks"][0]["state"] == "RUNNING", status


def offsets():
    result = kafka("kafka-get-offsets", "--topic", TOPIC, "--time", "-1")
    return sum(int(line.rsplit(":", 1)[1]) for line in result.stdout.splitlines())


def read_events():
    result = kafka("kafka-console-consumer", "--topic", TOPIC, "--from-beginning",
                   "--timeout-ms", "5000", "--property", "print.key=true",
                   check=False)
    if result.returncode and "TimeoutException" not in result.stderr:
        raise AssertionError(result.stderr)
    events = []
    for line in result.stdout.splitlines():
        key, value = line.split("\t", 1)
        events.append((key, json.loads(value)))
    return events


def event():
    listing_id = str(uuid.uuid4())
    value = {"id": str(uuid.uuid4()), "occurredAt": "2026-12-09T10:00:00Z",
             "payload": {"id": listing_id, "version": 1, "title": "Mountain bike",
                         "description": "Lightweight bicycle", "price": 12500,
                         "currency": "EUR", "status": "AVAILABLE"}}
    return listing_id, value


def insert(value):
    key, payload = value
    # Generated fixture values only; no external SQL inputs.
    return ("INSERT INTO outbox_event "
            "(id, created_at, aggregate_id, aggregate_type, event_type, payload) "
            f"VALUES ('{payload['id']}', now(), '{key}', 'Listing', '{TOPIC}', "
            f"'{json.dumps(payload)}'::jsonb);\n")


def transaction(statement):
    process = subprocess.Popen(COMPOSE + ["exec", "-T", "postgres", "psql", "-U",
                               "listing_service", "-d", "listing_service", "-qAt",
                               "-v", "ON_ERROR_STOP=1"], env=ENV, text=True,
                               stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                               stderr=subprocess.PIPE)
    process.stdin.write("BEGIN;\n" + statement + "SELECT 'inserted';\n")
    process.stdin.flush()
    if not select.select([process.stdout], [], [], 20)[0]:
        process.kill()
        process.communicate()
        raise AssertionError("Timed out waiting for transaction fixture")
    assert process.stdout.readline().strip() == "inserted", "Transaction did not insert fixture"
    return process


def finish(process, command):
    process.stdin.write(command + ";\n\\q\n")
    process.stdin.flush()
    output, error = process.communicate(timeout=20)
    assert process.returncode == 0, (output, error)


def verify_delivery():
    topics = kafka("kafka-topics", "--list").stdout.splitlines()
    assert {topic for topic in topics if not topic.startswith("__")} == {
        TOPIC, "connect-configs", "connect-offsets", "connect-status"}, topics
    committed, rolled_back, offline = event(), event(), event()
    baseline = offsets()
    process = transaction(insert(committed))
    try:
        time.sleep(3)
        assert offsets() == baseline, "Uncommitted event was published"
        finish(process, "COMMIT")
    finally:
        if process.poll() is None:
            process.kill()
            process.communicate()
    eventually(offsets, lambda count: count > baseline, "committed event delivery")
    process = transaction(insert(rolled_back))
    finish(process, "ROLLBACK")
    compose("stop", "connect")
    sql(insert(offline))
    # Recreate all containers while keeping every named volume, including WAL,
    # replication slot, Connect offsets and Kafka logs.
    compose("down")
    start()
    events = eventually(read_events,
                        lambda rows: any(value["id"] == offline[1]["id"] for _, value in rows),
                        "delivery of changes committed while Connect was stopped")
    for expected in (committed, offline):
        assert expected in events, (expected, events)
    assert not any(value["id"] == rolled_back[1]["id"] for _, value in events), events
    assert sql("SELECT count(*) FROM pg_replication_slots WHERE slot_name='listing_outbox' AND active;") == "1"
    assert sql("SELECT count(*) FROM pg_publication_tables WHERE pubname='listing_outbox' AND tablename='outbox_event';") == "1"
    print("PASS: topics, commit-only delivery, JSON/key routing, rollback and restart recovery", flush=True)


def search(query):
    result = request("/listings-v1/_search", {"query": {"bool": {
        "filter": [{"term": {"status": "AVAILABLE"}}], "must": [query]}}})
    return [hit["_id"] for hit in result["hits"]["hits"]]


def verify_search():
    mapping = request("/listings-v1/_mapping")["listings-v1"]["mappings"]
    assert mapping["dynamic"] == "strict", mapping
    for identity, title, description, status in (
        ("available", "Mountain bike", "Lightweight bicycle", "AVAILABLE"),
        ("reserved", "Mountain bike", "Lightweight bicycle", "RESERVED"),
        ("sold", "Mountain bike", "Lightweight bicycle", "SOLD"),
        ("description-only", "Road cycle", "Mountain travel", "AVAILABLE"),
    ):
        request(f"/listings-v1/_doc/{identity}?refresh=true", {
            "id": identity, "version": 1, "title": title, "description": description,
            "price": 12500, "currency": "EUR", "status": status}, "PUT")
    prefix = {"multi_match": {"query": "mount", "type": "bool_prefix", "fields": [
        "title.autocomplete", "title.autocomplete._2gram", "title.autocomplete._3gram"]}}
    assert search(prefix) == ["available"]
    prefix["multi_match"]["query"] = "moumt"
    assert search(prefix) == [], "Autocomplete unexpectedly corrected a typo"
    fuzzy = {"multi_match": {"query": "mountan", "fields": ["title^3", "description"],
                             "fuzziness": "AUTO", "prefix_length": 1, "max_expansions": 50}}
    assert set(search(fuzzy)) == {"available", "description-only"}
    compose("run", "--rm", "elasticsearch-init")
    compose("up", "-d", "--force-recreate", "--wait", "elasticsearch")
    assert set(search(fuzzy)) == {"available", "description-only"}
    print("PASS: prefix queries, fuzzy title/description queries, availability filter and index persistence", flush=True)


def main():
    print(f"Starting isolated infrastructure check: {PROJECT}", flush=True)
    try:
        # Seed a committed outbox row before the connector's first snapshot.
        compose("up", "-d", "--wait", "postgres")
        compose("up", "-d", "kafka-init", "elasticsearch-init")
        wait_for_services("kafka-init", "elasticsearch-init")
        # Test-only schema setup: normal startup delegates migrations to Spring Boot.
        subprocess.run([
            "docker", "run", "--rm", "--network", f"{PROJECT}_default",
            "--mount", f"type=bind,src={ROOT / 'src/main/resources/db/migration'},dst=/flyway/sql,readonly",
            "flyway/flyway:11.15.0",
            "-url=jdbc:postgresql://postgres:5432/listing_service",
            "-user=listing_service", "-password=listing_service", "migrate",
        ], env=ENV, text=True, check=True, capture_output=True, timeout=120)
        snapshot = event()
        sql(insert(snapshot))
        print("PASS: schema, topics and mapping initialized", flush=True)
        start()
        assert snapshot in eventually(read_events, lambda rows: snapshot in rows, "initial snapshot")
        print("PASS: initial committed outbox snapshot", flush=True)
        verify_delivery()
        verify_search()
        # Initialization is safe to repeat and preserves documents and topics.
        compose("run", "--rm", "kafka-init")
        compose("run", "--rm", "connect-init")
        print("PASS: repeatable initialization", flush=True)
    except BaseException as error:
        if isinstance(error, subprocess.CalledProcessError):
            print((error.stdout or "") + (error.stderr or ""), flush=True)
        print(compose("ps", "-a", check=False).stdout, flush=True)
        logs = compose("logs", "--no-color", "--tail", "80", check=False)
        print(logs.stdout + logs.stderr, flush=True)
        raise
    finally:
        compose("down", "--volumes", "--remove-orphans", check=False)


if __name__ == "__main__":
    main()
