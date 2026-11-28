ALTER TABLE skill
    ADD COLUMN custom_search_label VARCHAR(500) UNIQUE,
    ADD CONSTRAINT skill_from_esco_or_custom_check CHECK ((esco_uri IS NULL) <> (custom_search_label IS NULL));

ALTER TABLE candidate
    DROP COLUMN city,
    DROP COLUMN headline,
    DROP COLUMN summary,
    ADD COLUMN city_id             BIGINT REFERENCES city (id),
    ADD COLUMN willing_to_relocate BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN education_level     VARCHAR(20)
        CONSTRAINT candidate_education_level_check
            CHECK (education_level IN ('VOCATIONAL', 'SECONDARY', 'BACHELOR', 'MASTER', 'DOCTORATE')),
    ADD COLUMN field_of_study_code VARCHAR(4) REFERENCES field_of_study (code),
    ADD COLUMN experience          VARCHAR(30)
        CONSTRAINT candidate_experience_check
            CHECK (experience IN ('NONE', 'LESS_THAN_ONE_YEAR', 'ONE_TO_THREE_YEARS', 'THREE_TO_FIVE_YEARS',
                                  'FIVE_TO_TEN_YEARS', 'MORE_THAN_TEN_YEARS')),
    ADD CONSTRAINT candidate_field_of_study_requires_education_level_check
        CHECK (field_of_study_code IS NULL OR education_level IS NOT NULL);

ALTER TABLE candidate
    ALTER COLUMN willing_to_relocate DROP DEFAULT;

CREATE TABLE candidate_work_mode
(
    candidate_id UUID        NOT NULL REFERENCES candidate (id),
    work_mode    VARCHAR(10) NOT NULL
        CONSTRAINT candidate_work_mode_check CHECK (work_mode IN ('ONSITE', 'HYBRID', 'REMOTE')),
    PRIMARY KEY (candidate_id, work_mode)
);

CREATE TABLE candidate_skill
(
    candidate_id UUID NOT NULL REFERENCES candidate (id),
    skill_id     UUID NOT NULL REFERENCES skill (id),
    PRIMARY KEY (candidate_id, skill_id)
);

CREATE INDEX idx_candidate_skill_skill_id ON candidate_skill (skill_id);
