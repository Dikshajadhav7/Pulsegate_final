CREATE TABLE probe_results (
    id            BIGSERIAL PRIMARY KEY,
    endpoint_id   BIGINT      NOT NULL,
    -- Carried on every event so workspace-scoped reads never need to call
    -- the probe engine to learn which tenant an endpoint belongs to.
    workspace_id  BIGINT      NOT NULL,
    timestamp     TIMESTAMPTZ NOT NULL,
    status        TEXT        NOT NULL CHECK (status IN ('UP', 'DEGRADED', 'DOWN')),
    http_code     INT,
    latency_ms    INT,
    response_size INT,
    -- Doubles as the composite (endpoint_id, timestamp) index every trend
    -- query ranges over, and as the idempotency key for redelivered events.
    CONSTRAINT ux_probe_results_endpoint_time UNIQUE (endpoint_id, timestamp)
);

CREATE INDEX ix_probe_results_workspace_time ON probe_results (workspace_id, timestamp);

CREATE TABLE chain_results (
    id             BIGSERIAL PRIMARY KEY,
    chain_id       BIGINT      NOT NULL,
    endpoint_id    BIGINT      NOT NULL,
    workspace_id   BIGINT      NOT NULL,
    timestamp      TIMESTAMPTZ NOT NULL,
    overall_status TEXT        NOT NULL CHECK (overall_status IN ('PASS', 'FAIL')),
    steps          JSONB       NOT NULL,
    CONSTRAINT ux_chain_results_endpoint_time UNIQUE (endpoint_id, timestamp)
);
