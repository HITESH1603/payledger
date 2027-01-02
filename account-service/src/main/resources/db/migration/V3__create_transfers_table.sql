CREATE TABLE transfers (
                           id UUID PRIMARY KEY,
                           ledger_transaction_id UUID NOT NULL UNIQUE,
                           sender_user_id UUID NOT NULL,
                           source_account_id UUID NOT NULL,
                           destination_account_id UUID NOT NULL,
                           amount NUMERIC(19, 2) NOT NULL,
                           currency VARCHAR(3) NOT NULL DEFAULT 'INR',
                           idempotency_key VARCHAR(100) NOT NULL,
                           created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                           CONSTRAINT fk_transfers_ledger_transaction
                               FOREIGN KEY (ledger_transaction_id)
                                   REFERENCES ledger_transactions(id),

                           CONSTRAINT fk_transfers_source_account
                               FOREIGN KEY (source_account_id)
                                   REFERENCES accounts(id),

                           CONSTRAINT fk_transfers_destination_account
                               FOREIGN KEY (destination_account_id)
                                   REFERENCES accounts(id),

                           CONSTRAINT chk_transfers_amount CHECK (amount > 0),
                           CONSTRAINT chk_transfers_currency CHECK (currency = 'INR'),
                           CONSTRAINT chk_transfers_different_accounts
                               CHECK (source_account_id <> destination_account_id),

                           CONSTRAINT uq_transfers_sender_idempotency
                               UNIQUE (sender_user_id, idempotency_key)
);

CREATE INDEX idx_transfers_sender_created
    ON transfers(sender_user_id, created_at DESC);