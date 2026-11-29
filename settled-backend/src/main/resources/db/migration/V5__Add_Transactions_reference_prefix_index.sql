CREATE INDEX idx_transactions_reference_prefix
    ON transactions (reference varchar_pattern_ops);

DROP INDEX idx_transactions_reference;