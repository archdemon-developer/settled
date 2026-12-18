ALTER TABLE postings
    ADD CONSTRAINT chk_postings_amount_positive CHECK (amount > 0);

CREATE INDEX idx_accounts_code_prefix
    ON accounts (code varchar_pattern_ops);
    
DROP INDEX IF EXISTS idx_accounts_code;