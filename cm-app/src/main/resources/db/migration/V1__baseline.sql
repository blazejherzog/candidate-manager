CREATE TABLE processed_event
(
    event_id     UUID           NOT NULL,
    consumer     VARCHAR(255)   NOT NULL,
    processed_at TIMESTAMPTZ(6) NOT NULL,
    PRIMARY KEY (event_id, consumer)
);

CREATE INDEX idx_processed_event_processed_at
    ON processed_event (processed_at);

CREATE TABLE outbox_event
(
    id              UUID           PRIMARY KEY,
    event_type      VARCHAR(255)   NOT NULL,
    exchange        VARCHAR(255)   NOT NULL,
    routing_key     VARCHAR(255)   NOT NULL,
    payload         JSONB          NOT NULL,
    created_at      TIMESTAMPTZ(6) NOT NULL,
    published_at    TIMESTAMPTZ(6),
    sequence_number BIGINT GENERATED ALWAYS AS IDENTITY
);

CREATE INDEX idx_outbox_event_unpublished
    ON outbox_event (sequence_number)
    WHERE published_at IS NULL;

CREATE INDEX idx_outbox_event_published_at
    ON outbox_event (published_at)
    WHERE published_at IS NOT NULL;

CREATE TABLE candidate
(
    id           UUID           PRIMARY KEY,
    user_id      UUID           NOT NULL UNIQUE,
    email        VARCHAR(255)   NOT NULL UNIQUE,
    first_name   VARCHAR(255)   NOT NULL,
    last_name    VARCHAR(255)   NOT NULL,
    phone_number VARCHAR(16)
        CONSTRAINT candidate_phone_number_check CHECK (phone_number ~ '^\+[1-9][0-9]{7,14}$'),
    city         VARCHAR(100),
    headline     VARCHAR(120),
    summary      VARCHAR(2000),
    created_at   TIMESTAMPTZ(6) NOT NULL,
    updated_at   TIMESTAMPTZ(6) NOT NULL,
    version      BIGINT         NOT NULL
);

CREATE TABLE pending_registration
(
    id         UUID           PRIMARY KEY,
    created_at TIMESTAMPTZ(6) NOT NULL
);

CREATE INDEX idx_pending_registration_created_at
    ON pending_registration (created_at);
