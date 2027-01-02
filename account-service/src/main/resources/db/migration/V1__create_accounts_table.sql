CREATE TABLE accounts (
                          id UUID PRIMARY KEY,
                          user_id UUID NOT NULL,
                          account_number VARCHAR(20) NOT NULL UNIQUE,
                          currency VARCHAR(3) NOT NULL DEFAULT 'INR',
                          balance NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
                          status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                          version BIGINT NOT NULL DEFAULT 0,
                          created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                          updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                          CONSTRAINT chk_accounts_balance CHECK (balance >= 0),
                          CONSTRAINT chk_accounts_currency CHECK (currency = 'INR'),
                          CONSTRAINT chk_accounts_status CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED'))
);

CREATE INDEX idx_accounts_user_id ON accounts(user_id);