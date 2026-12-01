CREATE FUNCTION distance_km(first_latitude DOUBLE PRECISION, first_longitude DOUBLE PRECISION,
                            second_latitude DOUBLE PRECISION, second_longitude DOUBLE PRECISION)
    RETURNS DOUBLE PRECISION
    LANGUAGE sql
    IMMUTABLE
    STRICT
    PARALLEL SAFE
RETURN 6371.0 * 2 * asin(sqrt(
        power(sin(radians(second_latitude - first_latitude) / 2), 2)
            + cos(radians(first_latitude)) * cos(radians(second_latitude))
              * power(sin(radians(second_longitude - first_longitude) / 2), 2)));

CREATE TABLE matching_candidate
(
    candidate_id        UUID             PRIMARY KEY,
    profile_version     BIGINT           NOT NULL,
    complete            BOOLEAN          NOT NULL,
    latitude            DOUBLE PRECISION,
    longitude           DOUBLE PRECISION,
    willing_to_relocate BOOLEAN          NOT NULL,
    work_modes          VARCHAR(10)[]    NOT NULL,
    education_rank      SMALLINT,
    field_of_study_code VARCHAR(4),
    experience_rank     SMALLINT,
    updated_at          TIMESTAMPTZ(6)   NOT NULL
);

CREATE TABLE matching_candidate_skill
(
    candidate_id UUID NOT NULL REFERENCES matching_candidate (candidate_id) ON DELETE CASCADE,
    skill_id     UUID NOT NULL,
    PRIMARY KEY (candidate_id, skill_id)
);

CREATE INDEX idx_matching_candidate_skill_skill_id ON matching_candidate_skill (skill_id, candidate_id);

CREATE TABLE matching_request
(
    hiring_request_id    UUID             PRIMARY KEY,
    recruiter_user_id    UUID             NOT NULL,
    work_mode            VARCHAR(10)      NOT NULL,
    latitude             DOUBLE PRECISION,
    longitude            DOUBLE PRECISION,
    radius_km            INTEGER,
    min_education_rank   SMALLINT,
    field_of_study_codes VARCHAR(4)[]     NOT NULL,
    min_experience_rank  SMALLINT,
    required_skill_count INTEGER          NOT NULL CHECK (required_skill_count > 0),
    published_at         TIMESTAMPTZ(6)   NOT NULL,
    open_until           DATE             NOT NULL,
    closed               BOOLEAN          NOT NULL,
    CONSTRAINT matching_request_location_check
        CHECK (work_mode = 'REMOTE' OR (latitude IS NOT NULL AND longitude IS NOT NULL AND radius_km IS NOT NULL))
);

CREATE INDEX idx_matching_request_recruiter_user_id ON matching_request (recruiter_user_id);

CREATE TABLE matching_request_skill
(
    hiring_request_id UUID NOT NULL REFERENCES matching_request (hiring_request_id) ON DELETE CASCADE,
    skill_id          UUID NOT NULL,
    PRIMARY KEY (hiring_request_id, skill_id)
);

CREATE INDEX idx_matching_request_skill_skill_id ON matching_request_skill (skill_id, hiring_request_id);

CREATE TABLE candidate_match
(
    id                   UUID           PRIMARY KEY,
    hiring_request_id    UUID           NOT NULL REFERENCES matching_request (hiring_request_id),
    candidate_id         UUID           NOT NULL REFERENCES matching_candidate (candidate_id),
    matched_skill_count  INTEGER        NOT NULL,
    required_skill_count INTEGER        NOT NULL,
    status               VARCHAR(20)    NOT NULL CHECK (status IN ('PROPOSED')),
    created_at           TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT candidate_match_one_per_request_and_candidate UNIQUE (hiring_request_id, candidate_id),
    CONSTRAINT candidate_match_skill_counts_check CHECK (matched_skill_count BETWEEN 1 AND required_skill_count)
);

CREATE INDEX idx_candidate_match_candidate_id ON candidate_match (candidate_id);
