-- LedgerFlow initial schema.
-- Written in portable SQL so it runs on PostgreSQL (production) and H2 in PostgreSQL mode (tests).

CREATE TABLE users (
    id            UUID PRIMARY KEY,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(120) NOT NULL,
    user_role     VARCHAR(20)  NOT NULL,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_users_email UNIQUE (email)
);

CREATE TABLE accounts (
    id           UUID PRIMARY KEY,
    owner_id     UUID REFERENCES users (id),
    account_type VARCHAR(20)    NOT NULL,
    currency     VARCHAR(3)     NOT NULL,
    balance      NUMERIC(19, 2) NOT NULL DEFAULT 0,
    status       VARCHAR(20)    NOT NULL,
    version      BIGINT         NOT NULL DEFAULT 0,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    -- Last line of defence: even if application code had a bug,
    -- the database refuses to store a negative balance on a customer account.
    CONSTRAINT ck_accounts_non_negative CHECK (account_type = 'SYSTEM' OR balance >= 0)
);

CREATE INDEX idx_accounts_owner ON accounts (owner_id);

CREATE TABLE transactions (
    id                     UUID PRIMARY KEY,
    transaction_type       VARCHAR(20)    NOT NULL,
    status                 VARCHAR(20)    NOT NULL,
    amount                 NUMERIC(19, 2) NOT NULL,
    currency               VARCHAR(3)     NOT NULL,
    source_account_id      UUID REFERENCES accounts (id),
    destination_account_id UUID REFERENCES accounts (id),
    idempotency_key        VARCHAR(100)   NOT NULL,
    request_hash           VARCHAR(64)    NOT NULL,
    initiated_by           UUID           NOT NULL REFERENCES users (id),
    description            VARCHAR(255),
    failure_reason         VARCHAR(255),
    reversal_of            UUID REFERENCES transactions (id),
    created_at             TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at           TIMESTAMP WITH TIME ZONE,
    CONSTRAINT ck_transactions_amount_positive CHECK (amount > 0),
    -- Idempotency: the same client key can only ever create one transaction.
    CONSTRAINT uk_transactions_idempotency UNIQUE (initiated_by, idempotency_key),
    -- A transaction can be reversed at most once.
    CONSTRAINT uk_transactions_reversal_of UNIQUE (reversal_of)
);

CREATE INDEX idx_transactions_source ON transactions (source_account_id);
CREATE INDEX idx_transactions_destination ON transactions (destination_account_id);

CREATE TABLE ledger_entries (
    id             UUID PRIMARY KEY,
    transaction_id UUID           NOT NULL REFERENCES transactions (id),
    account_id     UUID           NOT NULL REFERENCES accounts (id),
    direction      VARCHAR(6)     NOT NULL,
    amount         NUMERIC(19, 2) NOT NULL,
    balance_after  NUMERIC(19, 2) NOT NULL,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_ledger_entries_amount_positive CHECK (amount > 0)
);

CREATE INDEX idx_ledger_entries_account_created ON ledger_entries (account_id, created_at);
CREATE INDEX idx_ledger_entries_transaction ON ledger_entries (transaction_id);

CREATE TABLE audit_logs (
    id          UUID PRIMARY KEY,
    actor_id    UUID,
    action      VARCHAR(50)   NOT NULL,
    entity_type VARCHAR(50)   NOT NULL,
    entity_id   VARCHAR(64),
    details     VARCHAR(1000),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_audit_logs_created ON audit_logs (created_at);
