-- Every "add duck" request carries an Idempotency-Key. The first request with a
-- key does the work and stores its response; a retry with the same key and the
-- same body gets the stored response back and changes nothing.

CREATE TABLE idempotency_key (
    idem_key         UUID        PRIMARY KEY,
    request_hash     CHAR(64)    NOT NULL,
    response_status  SMALLINT,
    response_body    TEXT,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Supports the hourly purge of keys older than 24 hours.
CREATE INDEX ix_idempotency_key_created_at ON idempotency_key (created_at);
