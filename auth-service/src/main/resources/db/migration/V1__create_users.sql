-- Identifiers are BIGINT rather than SERIAL/INT so no table has to be
-- migrated under load when it crosses 2^31 rows.
CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    email         VARCHAR(255) NOT NULL,
    password_hash TEXT         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Emails are normalised to lower case by the application; the unique index
-- on lower(email) guards against rows written by anything that skipped it.
CREATE UNIQUE INDEX ux_users_email ON users (lower(email));
