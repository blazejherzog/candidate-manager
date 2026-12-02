CREATE TABLE email_preference
(
    user_id    UUID           PRIMARY KEY,
    enabled    BOOLEAN        NOT NULL,
    updated_at TIMESTAMPTZ(6) NOT NULL
);

CREATE TABLE email_delivery
(
    id                UUID           PRIMARY KEY,
    notification_id   UUID           NOT NULL
        CONSTRAINT email_delivery_notification_unique UNIQUE REFERENCES notification (id) ON DELETE CASCADE,
    recipient_user_id UUID           NOT NULL,
    status            VARCHAR(10)    NOT NULL
        CONSTRAINT email_delivery_status_check CHECK (status IN ('PENDING', 'SENT', 'SKIPPED', 'FAILED')),
    attempts          INTEGER        NOT NULL DEFAULT 0,
    claimed_until     TIMESTAMPTZ(6),
    created_at        TIMESTAMPTZ(6) NOT NULL,
    finished_at       TIMESTAMPTZ(6),
    CONSTRAINT email_delivery_finished_check CHECK ((status = 'PENDING') = (finished_at IS NULL))
);

CREATE INDEX idx_email_delivery_pending ON email_delivery (recipient_user_id, created_at) WHERE status = 'PENDING';
CREATE INDEX idx_email_delivery_finished ON email_delivery (finished_at) WHERE status <> 'PENDING';
