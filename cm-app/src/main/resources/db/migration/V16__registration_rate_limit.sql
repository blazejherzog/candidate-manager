CREATE TABLE registration_attempt
(
    limit_key    VARCHAR(100)   NOT NULL,
    window_start TIMESTAMPTZ(6) NOT NULL,
    attempts     INTEGER        NOT NULL CONSTRAINT registration_attempt_attempts_check CHECK (attempts > 0),
    PRIMARY KEY (limit_key, window_start)
);

CREATE INDEX idx_registration_attempt_window_start
    ON registration_attempt (window_start);
