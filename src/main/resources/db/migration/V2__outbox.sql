-- One outbox row per posted journal. Publication status may change.
-- Inbox rows are insert-only: a duplicate event id is ignored.

CREATE TABLE outbox_events (
    id UUID PRIMARY KEY,
    aggregate_type VARCHAR(64) NOT NULL,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(128) NOT NULL,
    schema_version INTEGER NOT NULL DEFAULT 1,
    payload JSONB NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'PUBLISHED', 'DEAD')),
    retry_count INTEGER NOT NULL DEFAULT 0 CHECK (retry_count >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    last_error VARCHAR(1000)
);

CREATE UNIQUE INDEX uq_outbox_aggregate_event
    ON outbox_events (aggregate_id, event_type);

CREATE INDEX ix_outbox_pending
    ON outbox_events (next_attempt_at, created_at)
    WHERE status = 'PENDING';

CREATE TABLE inbox_events (
    event_id UUID PRIMARY KEY,
    consumer_name VARCHAR(64) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

REVOKE ALL ON outbox_events FROM ledger_app;
GRANT SELECT, INSERT, UPDATE ON outbox_events TO ledger_app;

REVOKE ALL ON inbox_events FROM ledger_app;
GRANT SELECT, INSERT ON inbox_events TO ledger_app;
