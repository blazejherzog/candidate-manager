CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE skill
(
    id              UUID         PRIMARY KEY,
    esco_uri        VARCHAR(255) UNIQUE,
    preferred_label VARCHAR(500) NOT NULL,
    skill_type      VARCHAR(20)  NOT NULL
        CONSTRAINT skill_type_check CHECK (skill_type IN ('SKILL', 'KNOWLEDGE'))
);

CREATE TABLE skill_alias
(
    skill_id     UUID         NOT NULL REFERENCES skill (id),
    label        VARCHAR(500) NOT NULL,
    language     VARCHAR(2)   NOT NULL
        CONSTRAINT skill_alias_language_check CHECK (language IN ('pl', 'en')),
    search_label VARCHAR(500) NOT NULL,
    PRIMARY KEY (skill_id, search_label)
);

CREATE INDEX idx_skill_alias_search_label_trigram
    ON skill_alias USING gin (search_label gin_trgm_ops);

CREATE INDEX idx_skill_alias_search_label_prefix
    ON skill_alias ((search_label COLLATE "C"));

CREATE TABLE city
(
    id           BIGINT           PRIMARY KEY,
    name         VARCHAR(200)     NOT NULL,
    municipality VARCHAR(200),
    county       VARCHAR(200),
    voivodeship  VARCHAR(40)      NOT NULL,
    latitude     DOUBLE PRECISION NOT NULL,
    longitude    DOUBLE PRECISION NOT NULL,
    population   INTEGER          NOT NULL,
    search_name  VARCHAR(200)     NOT NULL
);

CREATE INDEX idx_city_search_name_trigram
    ON city USING gin (search_name gin_trgm_ops);

CREATE INDEX idx_city_search_name_prefix
    ON city ((search_name COLLATE "C"));

CREATE TABLE field_of_study_group
(
    code VARCHAR(2)   PRIMARY KEY,
    name VARCHAR(200) NOT NULL
);

CREATE TABLE field_of_study
(
    code       VARCHAR(4)   PRIMARY KEY,
    group_code VARCHAR(2)   NOT NULL REFERENCES field_of_study_group (code),
    name       VARCHAR(200) NOT NULL
);
