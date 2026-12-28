CREATE TABLE chain_steps (
    id              BIGSERIAL PRIMARY KEY,
    endpoint_id     BIGINT      NOT NULL REFERENCES endpoints (id) ON DELETE CASCADE,
    step_order      INT         NOT NULL CHECK (step_order > 0),
    url             TEXT        NOT NULL,
    method          VARCHAR(10) NOT NULL DEFAULT 'GET',
    extractor       TEXT,
    -- Dependent steps usually authenticate with a value extracted earlier,
    -- for example Authorization: Bearer {{token}}, so steps carry headers.
    headers         JSONB,
    expected_status INT         NOT NULL DEFAULT 200 CHECK (expected_status BETWEEN 100 AND 599),
    UNIQUE (endpoint_id, step_order)
);
