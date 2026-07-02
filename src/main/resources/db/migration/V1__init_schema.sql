-- Karpay ACH Validation Service - initial schema
-- Requires PostgreSQL 13+ (gen_random_uuid() is built-in from v13 onwards).

CREATE TABLE fintechs (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(150) NOT NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE customers (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_type   VARCHAR(20)  NOT NULL DEFAULT 'UNKNOWN',
    document_number VARCHAR(50)  NOT NULL,
    name            VARCHAR(150),
    email           VARCHAR(150),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_customers_document UNIQUE (document_number)
);

CREATE TABLE bank_accounts (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id    UUID NOT NULL REFERENCES customers (id),
    bank_code      VARCHAR(10)  NOT NULL,
    account_type   VARCHAR(20)  NOT NULL,
    account_number VARCHAR(50)  NOT NULL,
    status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_bank_accounts_natural_key UNIQUE (customer_id, bank_code, account_number, account_type)
);

-- fintech_id and idempotency_key are additions beyond the minimal spec (see README "Supuestos"):
-- fintech_id enables multi-tenant traceability, idempotency_key enforces the anti-duplicate
-- requirement from Part 3 at the database level (belt-and-suspenders with the Redis cache).
CREATE TABLE validations (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id       UUID NOT NULL REFERENCES bank_accounts (id),
    fintech_id       UUID REFERENCES fintechs (id),
    request_id       UUID NOT NULL,
    idempotency_key  VARCHAR(200),
    status           VARCHAR(30)  NOT NULL DEFAULT 'PENDING',
    ach_reference    VARCHAR(100),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_validations_idempotency_key UNIQUE (idempotency_key)
);

CREATE INDEX idx_validations_ach_reference ON validations (ach_reference);
CREATE INDEX idx_validations_account_id ON validations (account_id);

-- app_users is an addition to support real JWT authentication with roles
-- (ADMIN / FINTECH / AUDITOR), since the minimal table set has no user store.
CREATE TABLE app_users (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username      VARCHAR(100) NOT NULL,
    password_hash VARCHAR(200) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    fintech_id    UUID REFERENCES fintechs (id),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_app_users_username UNIQUE (username)
);

-- Cross-cutting audit trail for traceability (Part 1, point 7 "Mantener trazabilidad").
CREATE TABLE audit_logs (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    entity_type VARCHAR(50)  NOT NULL,
    entity_id   VARCHAR(100) NOT NULL,
    action      VARCHAR(50)  NOT NULL,
    actor       VARCHAR(100) NOT NULL,
    payload     JSONB,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_audit_logs_entity ON audit_logs (entity_type, entity_id);

-- Tracks processed ACH webhook deliveries so repeated events are detected and ignored (Part 5).
CREATE TABLE webhook_events (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reference  VARCHAR(100) NOT NULL,
    status     VARCHAR(30)  NOT NULL,
    payload    JSONB,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_webhook_events_reference_status UNIQUE (reference, status)
);
