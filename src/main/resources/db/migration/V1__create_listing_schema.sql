CREATE TABLE listing (
    id uuid PRIMARY KEY,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    seller_id uuid NOT NULL,
    title text NOT NULL,
    description text NOT NULL,
    price bigint NOT NULL CHECK (price >= 0),
    currency text NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    status text NOT NULL CHECK (status IN ('AVAILABLE', 'RESERVED', 'SOLD')),
    version bigint NOT NULL CHECK (version > 0)
);

CREATE TABLE reservation (
    id uuid PRIMARY KEY,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    listing_id uuid NOT NULL REFERENCES listing (id),
    buyer_id uuid NOT NULL,
    status text NOT NULL CHECK (status IN ('ACTIVE', 'CANCELLED', 'COMPLETED', 'EXPIRED')),
    reserved_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK (expires_at > reserved_at)
);

CREATE UNIQUE INDEX reservation_one_active_per_listing
    ON reservation (listing_id) WHERE status = 'ACTIVE';

CREATE INDEX reservation_active_expiry
    ON reservation (expires_at, listing_id) WHERE status = 'ACTIVE';

CREATE TABLE outbox_event (
    id uuid PRIMARY KEY,
    created_at timestamptz NOT NULL,
    aggregate_id uuid NOT NULL REFERENCES listing (id),
    aggregate_type text NOT NULL,
    aggregate_version bigint NOT NULL CHECK (aggregate_version > 0),
    event_type text NOT NULL,
    payload jsonb NOT NULL,
    UNIQUE (aggregate_id, aggregate_version)
);

CREATE TABLE failed_event (
    id uuid PRIMARY KEY,
    created_at timestamptz NOT NULL,
    original_topic text NOT NULL,
    payload jsonb NOT NULL,
    error text NOT NULL
);
