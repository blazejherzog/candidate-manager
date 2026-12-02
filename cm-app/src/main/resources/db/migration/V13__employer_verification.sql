ALTER TABLE employer
    ADD COLUMN nip                        VARCHAR(10)
        CONSTRAINT employer_nip_check CHECK (nip ~ '^[0-9]{10}$'),
    ADD COLUMN verification_status       VARCHAR(20)    NOT NULL DEFAULT 'UNVERIFIED'
        CONSTRAINT employer_verification_status_check
            CHECK (verification_status IN ('UNVERIFIED', 'PENDING', 'VERIFIED', 'REJECTED')),
    ADD COLUMN verification_requested_at TIMESTAMPTZ(6),
    ADD COLUMN verification_decided_at   TIMESTAMPTZ(6),
    ADD COLUMN verification_decided_by   UUID,
    ADD COLUMN rejection_reason          VARCHAR(500),
    ADD COLUMN verified_company_name     VARCHAR(200),
    ADD COLUMN registry_result           VARCHAR(20)
        CONSTRAINT employer_registry_result_check CHECK (registry_result IN ('FOUND', 'NOT_FOUND', 'UNAVAILABLE')),
    ADD COLUMN registry_name             VARCHAR(500),
    ADD COLUMN registry_vat_status       VARCHAR(30),
    ADD COLUMN registry_address          VARCHAR(500),
    ADD COLUMN registry_checked_at       TIMESTAMPTZ(6),
    ADD CONSTRAINT employer_pending_has_identity_check
        CHECK (verification_status NOT IN ('PENDING', 'VERIFIED')
            OR (nip IS NOT NULL AND company_name IS NOT NULL AND verification_requested_at IS NOT NULL
                AND registry_result IS NOT NULL)),
    ADD CONSTRAINT employer_verified_has_approved_name_check
        CHECK (verification_status <> 'VERIFIED' OR verified_company_name IS NOT NULL),
    ADD CONSTRAINT employer_decided_check
        CHECK (verification_status NOT IN ('VERIFIED', 'REJECTED')
            OR (verification_decided_at IS NOT NULL AND verification_decided_by IS NOT NULL)),
    ADD CONSTRAINT employer_rejected_has_reason_check
        CHECK ((verification_status = 'REJECTED') = (rejection_reason IS NOT NULL));

ALTER TABLE employer
    ALTER COLUMN verification_status DROP DEFAULT;

CREATE INDEX idx_employer_verification_queue ON employer (verification_requested_at) WHERE verification_status = 'PENDING';
CREATE INDEX idx_employer_nip ON employer (nip);

ALTER TABLE notification
    ALTER COLUMN match_id DROP NOT NULL,
    ALTER COLUMN hiring_request_id DROP NOT NULL,
    ALTER COLUMN position_name DROP NOT NULL,
    DROP CONSTRAINT notification_type_check,
    ADD CONSTRAINT notification_type_check
        CHECK (type IN ('MATCH_PROPOSED', 'CANDIDATE_INTERESTED', 'RECRUITER_CONFIRMED', 'RECRUITER_DECLINED',
                        'MEETING_PROPOSED', 'MEETING_SCHEDULED', 'MEETING_SLOT_TAKEN', 'MEETING_NEEDS_NEW_SLOTS',
                        'EMPLOYER_VERIFIED', 'EMPLOYER_REJECTED')),
    ADD CONSTRAINT notification_match_reference_check
        CHECK (type IN ('EMPLOYER_VERIFIED', 'EMPLOYER_REJECTED')
            OR (match_id IS NOT NULL AND hiring_request_id IS NOT NULL AND position_name IS NOT NULL));
