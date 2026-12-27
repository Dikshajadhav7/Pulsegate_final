CREATE TABLE workspaces (
    id         BIGSERIAL PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    owner_id   BIGINT       NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX ix_workspaces_owner ON workspaces (owner_id);

CREATE TABLE workspace_members (
    workspace_id BIGINT      NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    user_id      BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role         VARCHAR(50) NOT NULL DEFAULT 'MEMBER'
        CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER')),
    PRIMARY KEY (workspace_id, user_id)
);

-- The primary key serves workspace-to-members lookups; login needs the
-- reverse direction to build the token's workspace claim.
CREATE INDEX ix_workspace_members_user ON workspace_members (user_id);

CREATE TABLE api_keys (
    id           BIGSERIAL PRIMARY KEY,
    workspace_id BIGINT       NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    key_prefix   VARCHAR(8)   NOT NULL,
    key_hash     TEXT         NOT NULL,
    name         VARCHAR(255),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at   TIMESTAMPTZ
);

CREATE UNIQUE INDEX ux_api_keys_hash ON api_keys (key_hash);
CREATE INDEX ix_api_keys_workspace ON api_keys (workspace_id);
