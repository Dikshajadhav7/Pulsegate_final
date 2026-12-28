CREATE TABLE sla_policies (
    id                   BIGSERIAL PRIMARY KEY,
    workspace_id         BIGINT           NOT NULL,
    endpoint_id          BIGINT           NOT NULL,
    -- Percentage of checks allowed to fail over the period: 0.1 means a
    -- 99.9% objective.
    error_budget_percent DOUBLE PRECISION NOT NULL CHECK (error_budget_percent > 0 AND error_budget_percent < 100),
    -- Capped at the 90 day result retention; a longer period would be
    -- computed over data that no longer exists.
    period_hours         INT              NOT NULL CHECK (period_hours BETWEEN 1 AND 2160),
    created_at           TIMESTAMPTZ      NOT NULL DEFAULT now()
);

CREATE INDEX ix_sla_policies_workspace ON sla_policies (workspace_id);

CREATE TABLE burn_rates (
    id                 BIGSERIAL PRIMARY KEY,
    policy_id          BIGINT           NOT NULL REFERENCES sla_policies (id) ON DELETE CASCADE,
    computed_at        TIMESTAMPTZ      NOT NULL,
    burn_rate          DOUBLE PRECISION,
    threshold_exceeded BOOLEAN          NOT NULL
);

CREATE INDEX ix_burn_rates_policy_time ON burn_rates (policy_id, computed_at DESC);

-- ShedLock coordination table: one replica computes burn rates per tick.
CREATE TABLE shedlock (
    name       VARCHAR(64)  PRIMARY KEY,
    lock_until TIMESTAMPTZ  NOT NULL,
    locked_at  TIMESTAMPTZ  NOT NULL,
    locked_by  VARCHAR(255) NOT NULL
);
