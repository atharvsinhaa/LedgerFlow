-- One SYSTEM settlement account per supported currency.
-- Money entering LedgerFlow (deposit) is debited from here; money leaving (withdrawal) is credited here.
-- These accounts may go negative: their balance mirrors the money held for customers,
-- so across every account of a currency the balances always add up to exactly zero.

INSERT INTO accounts (id, owner_id, account_type, currency, balance, status, version, created_at)
VALUES ('00000000-0000-0000-0000-000000000001', NULL, 'SYSTEM', 'INR', 0, 'ACTIVE', 0, CURRENT_TIMESTAMP);

INSERT INTO accounts (id, owner_id, account_type, currency, balance, status, version, created_at)
VALUES ('00000000-0000-0000-0000-000000000002', NULL, 'SYSTEM', 'USD', 0, 'ACTIVE', 0, CURRENT_TIMESTAMP);

INSERT INTO accounts (id, owner_id, account_type, currency, balance, status, version, created_at)
VALUES ('00000000-0000-0000-0000-000000000003', NULL, 'SYSTEM', 'EUR', 0, 'ACTIVE', 0, CURRENT_TIMESTAMP);
