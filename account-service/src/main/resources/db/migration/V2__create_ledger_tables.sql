
CREATE TABLE ledger_transactions (
                                     id UUID PRIMARY KEY,
                                     transaction_type VARCHAR(20) NOT NULL,
                                     reference VARCHAR(100),
                                     created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                     CONSTRAINT chk_ledger_transaction_type
                                         CHECK (transaction_type IN ('DEPOSIT', 'TRANSFER'))
);

CREATE TABLE ledger_entries (
                                id UUID PRIMARY KEY,
                                transaction_id UUID NOT NULL,
                                account_id UUID,
                                system_account VARCHAR(50),
                                entry_type VARCHAR(10) NOT NULL,
                                amount NUMERIC(19, 2) NOT NULL,
                                currency VARCHAR(3) NOT NULL DEFAULT 'INR',
                                description VARCHAR(255),
                                created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                CONSTRAINT fk_ledger_entries_transaction
                                    FOREIGN KEY (transaction_id)
                                        REFERENCES ledger_transactions(id),

                                CONSTRAINT fk_ledger_entries_account
                                    FOREIGN KEY (account_id)
                                        REFERENCES accounts(id),

                                CONSTRAINT chk_ledger_entry_account
                                    CHECK (
                                        (account_id IS NOT NULL AND system_account IS NULL)
                                            OR
                                        (account_id IS NULL AND system_account IS NOT NULL)
                                        ),

                                CONSTRAINT chk_ledger_entry_type
                                    CHECK (entry_type IN ('DEBIT', 'CREDIT')),

                                CONSTRAINT chk_ledger_entry_amount
                                    CHECK (amount > 0),

                                CONSTRAINT chk_ledger_entry_currency
                                    CHECK (currency = 'INR')
);

CREATE INDEX idx_ledger_entries_transaction_id
    ON ledger_entries(transaction_id);

CREATE INDEX idx_ledger_entries_account_created
    ON ledger_entries(account_id, created_at DESC);
