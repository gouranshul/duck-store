-- One row = the stock of one color and size at one unit price (a "lot").
-- The merge rule (one active lot per color, size and price) is enforced by
-- ux_duck_active_lot, so it holds under any number of concurrent requests
-- and any number of application instances.

CREATE TABLE duck (
    id          INTEGER       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    color       VARCHAR(10)   NOT NULL,
    size        VARCHAR(10)   NOT NULL,
    price       NUMERIC(10,2) NOT NULL,
    quantity    INTEGER       NOT NULL,
    deleted     BOOLEAN       NOT NULL DEFAULT FALSE,
    version     BIGINT        NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted_at  TIMESTAMPTZ,

    CONSTRAINT ck_duck_color    CHECK (color IN ('RED', 'GREEN', 'YELLOW', 'BLACK')),
    CONSTRAINT ck_duck_size     CHECK (size IN ('XLARGE', 'LARGE', 'MEDIUM', 'SMALL', 'XSMALL')),
    CONSTRAINT ck_duck_price    CHECK (price > 0),
    CONSTRAINT ck_duck_quantity CHECK (quantity >= 0),
    CONSTRAINT ck_duck_deleted  CHECK (deleted = (deleted_at IS NOT NULL))
);

-- The merge rule: at most one ACTIVE lot per (color, size, price).
-- Deleted rows are history and stay outside the index.
CREATE UNIQUE INDEX ux_duck_active_lot ON duck (color, size, price) WHERE NOT deleted;

-- Listing: active rows sorted by quantity.
CREATE INDEX ix_duck_active_quantity ON duck (quantity DESC, id) WHERE NOT deleted;
