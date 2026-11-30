CREATE TABLE hiring_request
(
    id                   UUID           PRIMARY KEY,
    recruiter_user_id    UUID           NOT NULL,
    position_name        VARCHAR(120)   NOT NULL,
    description          VARCHAR(1000),
    work_mode            VARCHAR(10)
        CONSTRAINT hiring_request_work_mode_check CHECK (work_mode IN ('ONSITE', 'HYBRID', 'REMOTE')),
    city_id              BIGINT REFERENCES city (id),
    radius_km            INTEGER
        CONSTRAINT hiring_request_radius_km_check CHECK (radius_km IN (10, 25, 50, 100, 200)),
    min_education_level  VARCHAR(20)
        CONSTRAINT hiring_request_min_education_level_check
            CHECK (min_education_level IN ('VOCATIONAL', 'SECONDARY', 'BACHELOR', 'MASTER', 'DOCTORATE')),
    min_experience       VARCHAR(30)
        CONSTRAINT hiring_request_min_experience_check
            CHECK (min_experience IN ('NONE', 'LESS_THAN_ONE_YEAR', 'ONE_TO_THREE_YEARS', 'THREE_TO_FIVE_YEARS',
                                      'FIVE_TO_TEN_YEARS', 'MORE_THAN_TEN_YEARS')),
    status               VARCHAR(10)    NOT NULL
        CONSTRAINT hiring_request_status_check CHECK (status IN ('DRAFT', 'OPEN', 'CLOSED')),
    published_at         TIMESTAMPTZ(6),
    open_until           DATE,
    closed_at            TIMESTAMPTZ(6),
    created_at           TIMESTAMPTZ(6) NOT NULL,
    updated_at           TIMESTAMPTZ(6) NOT NULL,
    version              BIGINT         NOT NULL,
    CONSTRAINT hiring_request_published_has_location_check
        CHECK (status = 'DRAFT' OR (work_mode = 'REMOTE' OR (work_mode IS NOT NULL AND city_id IS NOT NULL AND radius_km IS NOT NULL))),
    CONSTRAINT hiring_request_published_has_dates_check
        CHECK (status = 'DRAFT' OR (published_at IS NOT NULL AND open_until IS NOT NULL)),
    CONSTRAINT hiring_request_closed_has_date_check
        CHECK ((status = 'CLOSED') = (closed_at IS NOT NULL))
);

CREATE INDEX idx_hiring_request_recruiter_user_id ON hiring_request (recruiter_user_id, updated_at DESC);

CREATE TABLE hiring_request_skill
(
    hiring_request_id UUID NOT NULL REFERENCES hiring_request (id) ON DELETE CASCADE,
    skill_id          UUID NOT NULL REFERENCES skill (id),
    PRIMARY KEY (hiring_request_id, skill_id)
);

CREATE INDEX idx_hiring_request_skill_skill_id ON hiring_request_skill (skill_id);

CREATE TABLE hiring_request_field_of_study
(
    hiring_request_id   UUID       NOT NULL REFERENCES hiring_request (id) ON DELETE CASCADE,
    field_of_study_code VARCHAR(4) NOT NULL REFERENCES field_of_study (code),
    PRIMARY KEY (hiring_request_id, field_of_study_code)
);
