-- Rules with incident history are retired rather than deleted, so the
-- history keeps a rule to point at.
ALTER TABLE alert_rules ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT false;

CREATE TABLE incidents (
    id                        BIGSERIAL PRIMARY KEY,
    workspace_id              BIGINT      NOT NULL,
    endpoint_id               BIGINT      NOT NULL,
    rule_id                   BIGINT      NOT NULL REFERENCES alert_rules (id),
    -- Copied from the rule when the incident opens, so editing the rule
    -- later does not rewrite what was alerted on.
    severity                  TEXT        NOT NULL CHECK (severity IN ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW')),
    condition                 TEXT        NOT NULL,
    started_at                TIMESTAMPTZ NOT NULL,
    resolved_at               TIMESTAMPTZ,
    description               TEXT,
    status                    TEXT        NOT NULL CHECK (status IN ('OPEN', 'RESOLVED')),
    resolution                TEXT        CHECK (resolution IN ('RECOVERED', 'MANUAL', 'RULE_CHANGED', 'RULE_REMOVED')),
    resolved_by_user_id       BIGINT,
    -- Set while an upstream endpoint's incident explains this one.
    suppressed_by_incident_id BIGINT      REFERENCES incidents (id),
    -- Whether alert.fired went out; alert.resolved is only sent if it did.
    alerted                   BOOLEAN     NOT NULL DEFAULT false,
    CONSTRAINT ck_incidents_resolution CHECK ((status = 'OPEN') = (resolved_at IS NULL))
);

-- At most one open incident per rule. This is what makes opening idempotent
-- when the same breach is evaluated more than once.
CREATE UNIQUE INDEX ux_incidents_open_rule ON incidents (rule_id) WHERE status = 'OPEN';
CREATE INDEX ix_incidents_workspace_started ON incidents (workspace_id, started_at DESC);
CREATE INDEX ix_incidents_open_endpoint ON incidents (workspace_id, endpoint_id) WHERE status = 'OPEN';
CREATE INDEX ix_incidents_suppressed_by ON incidents (suppressed_by_incident_id) WHERE suppressed_by_incident_id IS NOT NULL;

CREATE TABLE incident_events (
    id          BIGSERIAL PRIMARY KEY,
    incident_id BIGINT      NOT NULL REFERENCES incidents (id) ON DELETE CASCADE,
    occurred_at TIMESTAMPTZ NOT NULL,
    type        TEXT        NOT NULL,
    detail      TEXT
);

CREATE INDEX ix_incident_events_incident ON incident_events (incident_id, occurred_at);
