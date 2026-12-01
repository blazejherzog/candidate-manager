ALTER TABLE matching_candidate
    ADD COLUMN user_id UUID,
    ADD COLUMN city_id BIGINT;

ALTER TABLE matching_request
    ADD COLUMN position_name VARCHAR(120),
    ADD COLUMN description   VARCHAR(1000),
    ADD COLUMN city_id       BIGINT;

ALTER TABLE candidate_match
    DROP CONSTRAINT candidate_match_status_check,
    ADD CONSTRAINT candidate_match_status_check
        CHECK (status IN ('PROPOSED', 'CANDIDATE_INTERESTED', 'CANDIDATE_DECLINED', 'RECRUITER_CONFIRMED',
                          'RECRUITER_DECLINED')),
    ADD COLUMN candidate_responded_at TIMESTAMPTZ(6),
    ADD COLUMN recruiter_responded_at TIMESTAMPTZ(6),
    ADD COLUMN version                BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT candidate_match_candidate_answer_check
        CHECK ((status = 'PROPOSED') = (candidate_responded_at IS NULL)),
    ADD CONSTRAINT candidate_match_recruiter_answer_check
        CHECK ((status IN ('RECRUITER_CONFIRMED', 'RECRUITER_DECLINED')) = (recruiter_responded_at IS NOT NULL));

ALTER TABLE candidate_match
    ALTER COLUMN version DROP DEFAULT;

CREATE TABLE notification
(
    id                UUID           PRIMARY KEY,
    source_event_id   UUID           NOT NULL UNIQUE,
    recipient_user_id UUID           NOT NULL,
    type              VARCHAR(30)    NOT NULL
        CONSTRAINT notification_type_check
            CHECK (type IN ('MATCH_PROPOSED', 'CANDIDATE_INTERESTED', 'RECRUITER_CONFIRMED', 'RECRUITER_DECLINED')),
    match_id          UUID           NOT NULL,
    hiring_request_id UUID           NOT NULL,
    position_name     VARCHAR(120)   NOT NULL,
    company_name      VARCHAR(200),
    created_at        TIMESTAMPTZ(6) NOT NULL,
    read_at           TIMESTAMPTZ(6)
);

CREATE INDEX idx_notification_recipient ON notification (recipient_user_id, created_at DESC);
CREATE INDEX idx_notification_unread ON notification (recipient_user_id) WHERE read_at IS NULL;
