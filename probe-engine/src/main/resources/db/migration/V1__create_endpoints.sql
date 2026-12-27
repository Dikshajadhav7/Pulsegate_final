CREATE TABLE endpoints (
    id                BIGSERIAL PRIMARY KEY,
    workspace_id      BIGINT      NOT NULL,
    name              VARCHAR(255) NOT NULL,
    url               TEXT        NOT NULL,
    method            VARCHAR(10) NOT NULL DEFAULT 'GET',
    frequency_minutes INT         NOT NULL DEFAULT 5 CHECK (frequency_minutes BETWEEN 1 AND 1440),
    headers           JSONB,
    expected_status   INT         NOT NULL DEFAULT 200 CHECK (expected_status BETWEEN 100 AND 599),
    extractor         TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- workspace_id has no foreign key: workspaces live in auth_db and the
-- database-per-service rule forbids cross-database constraints.
CREATE INDEX ix_endpoints_workspace ON endpoints (workspace_id);

CREATE TABLE probe_jobs (
    job_id      UUID PRIMARY KEY,
    endpoint_id BIGINT NOT NULL UNIQUE REFERENCES endpoints (id) ON DELETE CASCADE,
    next_run    TIMESTAMPTZ,
    cron_spec   TEXT   NOT NULL
);
