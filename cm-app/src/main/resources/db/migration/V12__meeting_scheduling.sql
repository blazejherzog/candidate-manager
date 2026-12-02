CREATE TABLE calendar_authorization
(
    state             VARCHAR(64)    PRIMARY KEY,
    recruiter_user_id UUID           NOT NULL,
    code_verifier     VARCHAR(128)   NOT NULL,
    expires_at        TIMESTAMPTZ(6) NOT NULL
);

CREATE INDEX idx_calendar_authorization_expires_at ON calendar_authorization (expires_at);

CREATE TABLE calendar_connection
(
    recruiter_user_id       UUID           PRIMARY KEY,
    provider                VARCHAR(20)    NOT NULL
        CONSTRAINT calendar_connection_provider_check CHECK (provider IN ('MICROSOFT')),
    account_email           VARCHAR(320)   NOT NULL,
    encrypted_refresh_token TEXT           NOT NULL,
    status                  VARCHAR(20)    NOT NULL
        CONSTRAINT calendar_connection_status_check CHECK (status IN ('CONNECTED', 'RECONNECT_REQUIRED')),
    connected_at            TIMESTAMPTZ(6) NOT NULL,
    updated_at              TIMESTAMPTZ(6) NOT NULL
);

CREATE TABLE meeting_proposal
(
    id                       UUID           PRIMARY KEY,
    match_id                 UUID           NOT NULL
        CONSTRAINT meeting_proposal_match_unique UNIQUE,
    hiring_request_id        UUID           NOT NULL,
    recruiter_user_id        UUID           NOT NULL,
    candidate_id             UUID           NOT NULL,
    candidate_user_id        UUID           NOT NULL,
    position_name            VARCHAR(120)   NOT NULL,
    company_name             VARCHAR(200),
    duration_minutes         INTEGER        NOT NULL
        CONSTRAINT meeting_proposal_duration_check CHECK (duration_minutes IN (30, 45, 60)),
    status                   VARCHAR(20)    NOT NULL
        CONSTRAINT meeting_proposal_status_check
            CHECK (status IN ('AWAITING_CANDIDATE', 'SCHEDULING', 'SCHEDULED', 'NEEDS_NEW_SLOTS')),
    chosen_slot_id           UUID,
    calendar_event_id        VARCHAR(500),
    join_url                 VARCHAR(2000),
    scheduling_attempts      INTEGER        NOT NULL DEFAULT 0,
    scheduling_claimed_until TIMESTAMPTZ(6),
    created_at               TIMESTAMPTZ(6) NOT NULL,
    updated_at               TIMESTAMPTZ(6) NOT NULL,
    version                  BIGINT         NOT NULL,
    CONSTRAINT meeting_proposal_chosen_slot_check
        CHECK ((status IN ('SCHEDULING', 'SCHEDULED')) = (chosen_slot_id IS NOT NULL)),
    CONSTRAINT meeting_proposal_calendar_event_check
        CHECK (calendar_event_id IS NULL OR status = 'SCHEDULED')
);

CREATE INDEX idx_meeting_proposal_scheduling ON meeting_proposal (updated_at) WHERE status = 'SCHEDULING';

CREATE TABLE meeting_slot
(
    id          UUID           PRIMARY KEY,
    proposal_id UUID           NOT NULL REFERENCES meeting_proposal (id) ON DELETE CASCADE,
    starts_at   TIMESTAMPTZ(6) NOT NULL,
    ends_at     TIMESTAMPTZ(6) NOT NULL,
    taken       BOOLEAN        NOT NULL,
    CONSTRAINT meeting_slot_order_check CHECK (ends_at > starts_at),
    CONSTRAINT meeting_slot_proposal_start_unique UNIQUE (proposal_id, starts_at)
);

ALTER TABLE meeting_proposal
    ADD CONSTRAINT meeting_proposal_chosen_slot_fk FOREIGN KEY (chosen_slot_id) REFERENCES meeting_slot (id);

ALTER TABLE notification
    DROP CONSTRAINT notification_type_check,
    ADD CONSTRAINT notification_type_check
        CHECK (type IN ('MATCH_PROPOSED', 'CANDIDATE_INTERESTED', 'RECRUITER_CONFIRMED', 'RECRUITER_DECLINED',
                        'MEETING_PROPOSED', 'MEETING_SCHEDULED', 'MEETING_SLOT_TAKEN', 'MEETING_NEEDS_NEW_SLOTS')),
    DROP CONSTRAINT notification_source_event_id_key,
    ADD CONSTRAINT notification_source_event_recipient_unique UNIQUE (source_event_id, recipient_user_id);
