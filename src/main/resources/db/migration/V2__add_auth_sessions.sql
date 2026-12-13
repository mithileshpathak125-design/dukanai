CREATE TABLE auth_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES app_users(id),
    business_id UUID NOT NULL REFERENCES businesses(id),
    token_hash CHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT auth_session_business_membership_fk
        FOREIGN KEY (business_id, user_id)
        REFERENCES business_memberships (business_id, user_id)
);

CREATE INDEX auth_sessions_user_idx ON auth_sessions (user_id, expires_at)
    WHERE revoked_at IS NULL;

INSERT INTO accounts (business_id, code, name, account_type, is_system)
SELECT b.id, defaults.code, defaults.name, defaults.account_type, TRUE
FROM businesses b
CROSS JOIN (VALUES
    ('CASH', 'Cash', 'asset'),
    ('BANK', 'Bank', 'asset'),
    ('ACCOUNTS_RECEIVABLE', 'Accounts receivable', 'asset'),
    ('INVENTORY', 'Inventory', 'asset'),
    ('INPUT_TAX', 'Input tax', 'asset'),
    ('SUPPLIER_ADVANCES', 'Supplier advances', 'asset'),
    ('ACCOUNTS_PAYABLE', 'Accounts payable', 'liability'),
    ('CUSTOMER_ADVANCES', 'Customer advances', 'liability'),
    ('OUTPUT_TAX', 'Output tax', 'liability'),
    ('SALES', 'Sales', 'income'),
    ('PURCHASES', 'Purchases', 'expense')
) AS defaults(code, name, account_type)
ON CONFLICT (business_id, code) DO NOTHING;
