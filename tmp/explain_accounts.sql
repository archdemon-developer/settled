BEGIN;

INSERT INTO accounts (code, name, type)
SELECT 'EXP' || lpad(g::text, 7, '0'), 'Exp ' || g, (SELECT type FROM accounts LIMIT 1)
FROM generate_series(1, 200000) g;

INSERT INTO transactions (reference, posted_at)
SELECT 'REF' || lpad(g::text, 7, '0'), now()
FROM generate_series(1, 200000) g;

ANALYZE accounts;
ANALYZE transactions;

\echo '=== accounts: exact code ==='
EXPLAIN ANALYZE SELECT * FROM accounts WHERE code = 'EXP0000500';

\echo '=== accounts: code prefix ==='
EXPLAIN ANALYZE SELECT * FROM accounts WHERE code LIKE 'EXP00012%';

\echo '=== transactions: exact reference ==='
EXPLAIN ANALYZE SELECT * FROM transactions WHERE reference = 'REF0000500';

\echo '=== transactions: reference prefix ==='
EXPLAIN ANALYZE SELECT * FROM transactions WHERE reference LIKE 'REF00012%';

ROLLBACK;