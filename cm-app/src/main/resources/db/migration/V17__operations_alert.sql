CREATE TABLE operations_alert
(
    alert_key      VARCHAR(255)   PRIMARY KEY,
    last_raised_at TIMESTAMPTZ(6) NOT NULL
);
