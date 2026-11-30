CREATE TABLE employer
(
    id                  UUID           PRIMARY KEY,
    user_id             UUID           NOT NULL UNIQUE,
    email               VARCHAR(255)   NOT NULL UNIQUE,
    first_name          VARCHAR(255)   NOT NULL,
    last_name           VARCHAR(255)   NOT NULL,
    phone_number        VARCHAR(16)
        CONSTRAINT employer_phone_number_check CHECK (phone_number ~ '^\+[1-9][0-9]{7,14}$'),
    company_name        VARCHAR(200),
    company_description VARCHAR(500),
    website             VARCHAR(255),
    city_id             BIGINT REFERENCES city (id),
    created_at          TIMESTAMPTZ(6) NOT NULL,
    updated_at          TIMESTAMPTZ(6) NOT NULL,
    version             BIGINT         NOT NULL
);
