CREATE TABLE alert_rules (
    id                 BIGSERIAL PRIMARY KEY,
    workspace_id       BIGINT      NOT NULL,
    endpoint_id        BIGINT      NOT NULL,
    condition          TEXT        NOT NULL
        CHECK (condition IN ('DOWN', 'HTTP_500', 'HTTP_4XX', 'LATENCY', 'CHAIN_FAILURE', 'BURN_RATE')),
    -- The condition's parameter: milliseconds for LATENCY, a minimum burn
    -- rate for BURN_RATE (0 defers to the SLA policy's own threshold), unused
    -- by the status conditions.
    threshold          INT         NOT NULL DEFAULT 0 CHECK (threshold >= 0),
    -- Breaching evaluations required in a row before the rule fires, so a
    -- single slow or dropped check does not page anyone.
    consecutive_checks INT         NOT NULL DEFAULT 1 CHECK (consecutive_checks BETWEEN 1 AND 20),
    severity           TEXT        NOT NULL DEFAULT 'HIGH'
        CHECK (severity IN ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW')),
    active             BOOLEAN     NOT NULL DEFAULT true,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ix_alert_rules_endpoint_active ON alert_rules (endpoint_id) WHERE active;
CREATE INDEX ix_alert_rules_workspace ON alert_rules (workspace_id);

-- Per-rule evaluation state. last_event_at makes evaluation idempotent: an
-- event at or before the last one applied is a redelivery and changes nothing.
CREATE TABLE rule_states (
    rule_id              BIGINT      PRIMARY KEY REFERENCES alert_rules (id) ON DELETE CASCADE,
    consecutive_breaches INT         NOT NULL,
    last_event_at        TIMESTAMPTZ NOT NULL
);
