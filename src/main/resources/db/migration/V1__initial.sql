CREATE TYPE listing_status AS ENUM ('AVAILABLE', 'RESERVED', 'SOLD');

CREATE TYPE reservation_status AS ENUM ('ACTIVE', 'CANCELLED', 'COMPLETED', 'EXPIRED');

CREATE TABLE listings (
    id uuid PRIMARY KEY,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    seller_id uuid NOT NULL,
    title text NOT NULL,
    description text NOT NULL,
    price bigint NOT NULL CHECK (price >= 0),
    currency text NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    status listing_status NOT NULL,
    version bigint NOT NULL CHECK (version > 0)
);

CREATE TABLE reservations (
    id uuid PRIMARY KEY,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    listing_id uuid NOT NULL REFERENCES listings (id),
    buyer_id uuid NOT NULL,
    reserved_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK (expires_at > reserved_at),
    status reservation_status NOT NULL
);

CREATE UNIQUE INDEX uq_reservations_listing_id_active
    ON reservations (listing_id) WHERE status = 'ACTIVE';

CREATE INDEX idx_reservations_expires_at_listing_id_active
    ON reservations (expires_at, listing_id) WHERE status = 'ACTIVE';

CREATE TABLE outbox (
    id uuid PRIMARY KEY,
    created_at timestamptz NOT NULL,
    aggregate_id uuid NOT NULL,
    aggregate_type text NOT NULL,
    event_type text NOT NULL,
    payload jsonb NOT NULL
);

CREATE TABLE failed_events (
    id uuid PRIMARY KEY,
    created_at timestamptz NOT NULL,
    event_type text NOT NULL,
    payload jsonb NOT NULL,
    error text NOT NULL
);
