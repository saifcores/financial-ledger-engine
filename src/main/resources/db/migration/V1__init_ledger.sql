-- MVP chart of accounts: WALLET_LIABILITY and CLEARING_ASSET.
-- Currency is VARCHAR(3), not CHAR(3), so values are not blank-padded.
-- Only POSTED financial transactions are stored.

CREATE TABLE wallets (
    id UUID PRIMARY KEY,
    wallet_reference VARCHAR(64) NOT NULL UNIQUE,
    customer_reference VARCHAR(128) NOT NULL,
    currency VARCHAR(3) NOT NULL CHECK (currency = 'XOF'),
    status VARCHAR(16) NOT NULL
        CHECK (status IN ('ACTIVE', 'SUSPENDED', 'CLOSED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE ledger_accounts (
    id UUID PRIMARY KEY,
    account_reference VARCHAR(64) NOT NULL UNIQUE,
    account_type VARCHAR(24) NOT NULL
        CHECK (account_type IN ('WALLET_LIABILITY', 'CLEARING_ASSET')),
    normal_balance VARCHAR(6) NOT NULL
        CHECK (normal_balance IN ('DEBIT', 'CREDIT')),
    wallet_id UUID REFERENCES wallets (id),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'XOF'),
    status VARCHAR(16) NOT NULL
        CHECK (status IN ('ACTIVE', 'SUSPENDED', 'CLOSED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_wallet_ledger_account
    ON ledger_accounts (wallet_id)
    WHERE wallet_id IS NOT NULL;

CREATE TABLE wallet_balances (
    wallet_id UUID PRIMARY KEY REFERENCES wallets (id),
    ledger_balance BIGINT NOT NULL DEFAULT 0,
    available_balance BIGINT NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (ledger_balance >= 0),
    CHECK (available_balance >= 0),
    CHECK (ledger_balance = available_balance)
);

CREATE TABLE financial_transactions (
    id UUID PRIMARY KEY,
    transaction_reference VARCHAR(64) NOT NULL UNIQUE,
    transaction_type VARCHAR(24) NOT NULL
        CHECK (transaction_type IN (
            'CREDIT', 'DEBIT', 'TRANSFER', 'REVERSAL', 'ADJUSTMENT')),
    status VARCHAR(16) NOT NULL CHECK (status = 'POSTED'),
    amount BIGINT NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'XOF'),
    source_reference VARCHAR(128),
    destination_reference VARCHAR(128),
    reversal_of UUID REFERENCES financial_transactions (id),
    reason VARCHAR(512),
    initiated_by VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    posted_at TIMESTAMPTZ NOT NULL
);

CREATE UNIQUE INDEX uq_single_full_reversal
    ON financial_transactions (reversal_of)
    WHERE reversal_of IS NOT NULL
      AND transaction_type = 'REVERSAL'
      AND status = 'POSTED';

CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    transaction_id UUID NOT NULL REFERENCES financial_transactions (id),
    account_id UUID NOT NULL REFERENCES ledger_accounts (id),
    entry_side VARCHAR(6) NOT NULL CHECK (entry_side IN ('DEBIT', 'CREDIT')),
    amount BIGINT NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'XOF'),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ix_ledger_entries_account_created
    ON ledger_entries (account_id, created_at, id);

CREATE INDEX ix_ledger_entries_transaction
    ON ledger_entries (transaction_id);

CREATE TABLE idempotency_records (
    id UUID PRIMARY KEY,
    scope VARCHAR(128) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    transaction_id UUID REFERENCES financial_transactions (id),
    response_status INTEGER,
    response_body JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (scope, idempotency_key)
);

INSERT INTO ledger_accounts (
    id,
    account_reference,
    account_type,
    normal_balance,
    wallet_id,
    currency,
    status
) VALUES (
    '00000000-0000-0000-0000-000000000001',
    'SYS-CLEARING-XOF',
    'CLEARING_ASSET',
    'DEBIT',
    NULL,
    'XOF',
    'ACTIVE'
);

CREATE OR REPLACE FUNCTION reject_ledger_entry_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'ledger entries are immutable';
END;
$$;

CREATE TRIGGER trg_ledger_entries_no_mutation
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW
    EXECUTE FUNCTION reject_ledger_entry_mutation();

CREATE OR REPLACE FUNCTION assert_journal_balanced()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    debit_sum bigint;
    credit_sum bigint;
    line_count bigint;
    currency_count bigint;
BEGIN
    SELECT
        COALESCE(SUM(amount) FILTER (WHERE entry_side = 'DEBIT'), 0)::bigint,
        COALESCE(SUM(amount) FILTER (WHERE entry_side = 'CREDIT'), 0)::bigint,
        COUNT(*),
        COUNT(DISTINCT currency)
    INTO debit_sum, credit_sum, line_count, currency_count
    FROM ledger_entries
    WHERE transaction_id = NEW.transaction_id;

    IF line_count < 2
        OR debit_sum <> credit_sum
        OR currency_count <> 1 THEN
        RAISE EXCEPTION 'unbalanced journal %', NEW.transaction_id;
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER trg_journal_balanced
    AFTER INSERT ON ledger_entries
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION assert_journal_balanced();

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ledger_app') THEN
        CREATE ROLE ledger_app NOLOGIN;
    END IF;
END
$$;

GRANT SELECT, INSERT ON
    wallets,
    ledger_accounts,
    financial_transactions,
    ledger_entries
TO ledger_app;

GRANT SELECT, INSERT, UPDATE ON
    wallet_balances,
    idempotency_records
TO ledger_app;

REVOKE UPDATE, DELETE ON ledger_entries FROM ledger_app;
REVOKE UPDATE, DELETE ON financial_transactions FROM ledger_app;
