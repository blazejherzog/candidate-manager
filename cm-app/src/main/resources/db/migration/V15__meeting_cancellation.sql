ALTER TABLE meeting_proposal
    ADD COLUMN cancelled_by            VARCHAR(10)
        CONSTRAINT meeting_proposal_cancelled_by_check CHECK (cancelled_by IN ('RECRUITER', 'CANDIDATE')),
    ADD COLUMN cancelled_at            TIMESTAMPTZ(6),
    ADD COLUMN cancellation_reason     VARCHAR(500),
    ADD COLUMN reschedule_requested_at TIMESTAMPTZ(6),
    ADD COLUMN reschedule_reason       VARCHAR(500),
    DROP CONSTRAINT meeting_proposal_status_check,
    ADD CONSTRAINT meeting_proposal_status_check
        CHECK (status IN ('AWAITING_CANDIDATE', 'SCHEDULING', 'SCHEDULED', 'NEEDS_NEW_SLOTS', 'CANCELLED')),
    DROP CONSTRAINT meeting_proposal_chosen_slot_check,
    ADD CONSTRAINT meeting_proposal_chosen_slot_check
        CHECK ((status IN ('SCHEDULING', 'SCHEDULED', 'CANCELLED')) = (chosen_slot_id IS NOT NULL)),
    ADD CONSTRAINT meeting_proposal_cancelled_check
        CHECK ((status = 'CANCELLED') = (cancelled_by IS NOT NULL AND cancelled_at IS NOT NULL)),
    ADD CONSTRAINT meeting_proposal_cancellation_reason_check
        CHECK (cancellation_reason IS NULL OR status = 'CANCELLED'),
    ADD CONSTRAINT meeting_proposal_reschedule_request_check
        CHECK (reschedule_requested_at IS NULL OR status = 'NEEDS_NEW_SLOTS'),
    ADD CONSTRAINT meeting_proposal_reschedule_reason_check
        CHECK (reschedule_reason IS NULL OR reschedule_requested_at IS NOT NULL);

ALTER TABLE meeting_slot
    DROP CONSTRAINT meeting_slot_proposal_start_unique,
    ADD CONSTRAINT meeting_slot_proposal_start_unique UNIQUE (proposal_id, starts_at) DEFERRABLE INITIALLY DEFERRED;

CREATE TABLE meeting_calendar_cancellation
(
    id                UUID           PRIMARY KEY,
    proposal_id       UUID           NOT NULL REFERENCES meeting_proposal (id) ON DELETE CASCADE,
    recruiter_user_id UUID           NOT NULL,
    calendar_event_id VARCHAR(500)   NOT NULL
        CONSTRAINT meeting_calendar_cancellation_event_unique UNIQUE,
    meeting_key       UUID           NOT NULL,
    comment           VARCHAR(700)   NOT NULL,
    status            VARCHAR(10)    NOT NULL
        CONSTRAINT meeting_calendar_cancellation_status_check CHECK (status IN ('PENDING', 'DONE', 'ABANDONED')),
    attempts          INTEGER        NOT NULL DEFAULT 0,
    claimed_until     TIMESTAMPTZ(6),
    created_at        TIMESTAMPTZ(6) NOT NULL,
    finished_at       TIMESTAMPTZ(6),
    CONSTRAINT meeting_calendar_cancellation_finished_check CHECK ((status = 'PENDING') = (finished_at IS NULL))
);

CREATE INDEX idx_meeting_calendar_cancellation_pending
    ON meeting_calendar_cancellation (created_at) WHERE status = 'PENDING';
CREATE INDEX idx_meeting_calendar_cancellation_recruiter_pending
    ON meeting_calendar_cancellation (recruiter_user_id) WHERE status = 'PENDING';

ALTER TABLE notification
    DROP CONSTRAINT notification_type_check,
    ADD CONSTRAINT notification_type_check
        CHECK (type IN ('MATCH_PROPOSED', 'CANDIDATE_INTERESTED', 'RECRUITER_CONFIRMED', 'RECRUITER_DECLINED',
                        'MEETING_PROPOSED', 'MEETING_SCHEDULED', 'MEETING_SLOT_TAKEN', 'MEETING_NEEDS_NEW_SLOTS',
                        'EMPLOYER_VERIFIED', 'EMPLOYER_REJECTED', 'MEETING_RESCHEDULED',
                        'MEETING_CANCELLED_BY_RECRUITER', 'MEETING_CANCELLED_BY_CANDIDATE',
                        'MEETING_RESCHEDULE_REQUESTED'));
