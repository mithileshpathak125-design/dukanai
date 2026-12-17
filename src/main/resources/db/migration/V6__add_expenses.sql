CREATE TABLE IF NOT EXISTS expenses (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    branch_id UUID NOT NULL,
    expense_date DATE NOT NULL,
    category VARCHAR(120) NOT NULL,
    description VARCHAR(500) NOT NULL,
    payee VARCHAR(200),
    amount NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency_code CHAR(3) NOT NULL DEFAULT 'INR',
    payment_method VARCHAR(20) NOT NULL
        CHECK (payment_method IN ('cash', 'bank', 'upi_manual', 'other')),
    reference VARCHAR(120),
    notes VARCHAR(1000),
    created_by UUID NOT NULL REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (id, business_id),
    CONSTRAINT expenses_branch_business_fk
        FOREIGN KEY (branch_id, business_id) REFERENCES branches(id, business_id)
);

CREATE INDEX IF NOT EXISTS expenses_business_date_idx ON expenses (business_id, expense_date DESC);

INSERT INTO accounts (business_id, code, name, account_type, is_system)
SELECT b.id, 'OTHER_EXPENSES', 'Other expenses', 'expense', TRUE
FROM businesses b
WHERE NOT EXISTS (
    SELECT 1
    FROM accounts a
    WHERE a.business_id = b.id AND a.code = 'OTHER_EXPENSES'
);
