-- Demo data, loaded at start-up only with the "demo" profile (SPRING_PROFILES_ACTIVE=demo).
-- Red Large and Yellow Small each have two lots at different unit prices,
-- so the cheapest-lot-first quote can be tried straight away.
-- Safe to re-run: existing active lots are left untouched.

INSERT INTO duck (color, size, price, quantity) VALUES
    ('RED',    'XLARGE', 200.00, 10000),
    ('RED',    'LARGE',   10.00,   100),
    ('RED',    'LARGE',   12.00,   200),
    ('RED',    'MEDIUM',  20.00,   500),
    ('RED',    'SMALL',    5.00,  1500),
    ('GREEN',  'XLARGE',  45.00,    60),
    ('GREEN',  'LARGE',   30.00,   250),
    ('GREEN',  'MEDIUM',  18.50,   800),
    ('GREEN',  'XSMALL',   2.75,  3000),
    ('YELLOW', 'LARGE',   25.00,   400),
    ('YELLOW', 'MEDIUM',  15.00,  1200),
    ('YELLOW', 'SMALL',    4.99,  2000),
    ('YELLOW', 'SMALL',    5.49,   900),
    ('YELLOW', 'XSMALL',   2.49,  5000),
    ('BLACK',  'XLARGE',  99.99,    25),
    ('BLACK',  'LARGE',   35.00,   150),
    ('BLACK',  'MEDIUM',  22.00,   600),
    ('BLACK',  'SMALL',    6.00,  1000),
    ('BLACK',  'XSMALL',   3.33,  2500),
    ('GREEN',  'SMALL',    5.50,     0)
ON CONFLICT (color, size, price) WHERE NOT deleted DO NOTHING;
