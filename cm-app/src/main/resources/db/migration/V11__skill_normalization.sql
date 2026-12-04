ALTER TABLE skill
    ADD COLUMN normalization_status        VARCHAR(10)
        CONSTRAINT skill_normalization_status_check
            CHECK (normalization_status IN ('PENDING', 'MERGED', 'PROMOTED', 'REJECTED')),
    ADD COLUMN normalization_attempts      INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN normalization_claimed_until TIMESTAMPTZ(6),
    ADD COLUMN merged_into_skill_id        UUID REFERENCES skill (id);

UPDATE skill
SET normalization_status = 'PENDING'
WHERE custom_search_label IS NOT NULL;

ALTER TABLE skill
    ADD CONSTRAINT skill_custom_has_normalization_status_check
        CHECK ((custom_search_label IS NULL) = (normalization_status IS NULL)),
    ADD CONSTRAINT skill_merged_has_target_check
        CHECK ((normalization_status = 'MERGED') = (merged_into_skill_id IS NOT NULL));

CREATE INDEX idx_skill_pending_normalization ON skill (id) WHERE normalization_status = 'PENDING';
