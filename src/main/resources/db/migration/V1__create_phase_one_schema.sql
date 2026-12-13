CREATE TABLE businesses (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    legal_name VARCHAR(200) NOT NULL,
    trade_name VARCHAR(200),
    business_type VARCHAR(80) NOT NULL,
    email VARCHAR(320),
    phone VARCHAR(32),
    address_line1 VARCHAR(200),
    address_line2 VARCHAR(200),
    city VARCHAR(100),
    state_code VARCHAR(10),
    postal_code VARCHAR(20),
    country_code CHAR(2) NOT NULL DEFAULT 'IN',
    currency_code CHAR(3) NOT NULL DEFAULT 'INR',
    time_zone VARCHAR(60) NOT NULL DEFAULT 'Asia/Kolkata',
    gst_registration_status VARCHAR(20) NOT NULL DEFAULT 'not_registered'
        CHECK (gst_registration_status IN ('not_registered', 'registered', 'composition', 'unverified')),
    gstin VARCHAR(15),
    gstin_verified BOOLEAN NOT NULL DEFAULT FALSE,
    financial_year_start_month SMALLINT NOT NULL DEFAULT 4
        CHECK (financial_year_start_month BETWEEN 1 AND 12),
    financial_year_start_day SMALLINT NOT NULL DEFAULT 1
        CHECK (financial_year_start_day BETWEEN 1 AND 31),
    invoice_number_prefix VARCHAR(20),
    onboarding_completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at TIMESTAMPTZ,
    CONSTRAINT businesses_gstin_format CHECK (gstin IS NULL OR gstin ~ '^[0-9A-Z]{15}$')
);

CREATE UNIQUE INDEX businesses_gstin_unique
    ON businesses (gstin) WHERE gstin IS NOT NULL AND archived_at IS NULL;

CREATE TABLE app_users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(320) NOT NULL,
    email_normalized VARCHAR(320) NOT NULL UNIQUE,
    phone VARCHAR(32),
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(160) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'active'
        CHECK (status IN ('active', 'invited', 'suspended', 'closed')),
    email_verified_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE business_memberships (
    business_id UUID NOT NULL REFERENCES businesses(id),
    user_id UUID NOT NULL REFERENCES app_users(id),
    role VARCHAR(30) NOT NULL
        CHECK (role IN ('owner', 'admin', 'manager', 'cashier', 'inventory', 'accountant', 'auditor')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    revoked_at TIMESTAMPTZ,
    PRIMARY KEY (business_id, user_id)
);

CREATE INDEX business_memberships_user_idx ON business_memberships (user_id)
    WHERE revoked_at IS NULL;

CREATE TABLE branches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    code VARCHAR(30) NOT NULL,
    name VARCHAR(160) NOT NULL,
    address_line1 VARCHAR(200),
    address_line2 VARCHAR(200),
    city VARCHAR(100),
    state_code VARCHAR(10),
    postal_code VARCHAR(20),
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at TIMESTAMPTZ,
    UNIQUE (id, business_id),
    UNIQUE (business_id, code)
);

CREATE UNIQUE INDEX branches_one_default_per_business
    ON branches (business_id) WHERE is_default AND archived_at IS NULL;

CREATE TABLE product_categories (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    name VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at TIMESTAMPTZ,
    UNIQUE (id, business_id),
    UNIQUE (business_id, name)
);

CREATE TABLE units (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    name VARCHAR(80) NOT NULL,
    abbreviation VARCHAR(20) NOT NULL,
    decimal_places SMALLINT NOT NULL DEFAULT 0 CHECK (decimal_places BETWEEN 0 AND 6),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at TIMESTAMPTZ,
    UNIQUE (id, business_id),
    UNIQUE (business_id, abbreviation)
);

CREATE TABLE products (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    category_id UUID,
    unit_id UUID NOT NULL,
    sku VARCHAR(80),
    barcode VARCHAR(100),
    name VARCHAR(200) NOT NULL,
    description TEXT,
    product_type VARCHAR(20) NOT NULL DEFAULT 'stock'
        CHECK (product_type IN ('stock', 'service')),
    sale_price NUMERIC(19, 4) NOT NULL DEFAULT 0 CHECK (sale_price >= 0),
    purchase_price NUMERIC(19, 4) NOT NULL DEFAULT 0 CHECK (purchase_price >= 0),
    tax_classification VARCHAR(80),
    tax_rate NUMERIC(7, 4) NOT NULL DEFAULT 0 CHECK (tax_rate BETWEEN 0 AND 100),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at TIMESTAMPTZ,
    UNIQUE (id, business_id),
    CONSTRAINT products_category_business_fk
        FOREIGN KEY (category_id, business_id) REFERENCES product_categories(id, business_id),
    CONSTRAINT products_unit_business_fk
        FOREIGN KEY (unit_id, business_id) REFERENCES units(id, business_id)
);

CREATE UNIQUE INDEX products_business_sku_unique
    ON products (business_id, lower(sku)) WHERE sku IS NOT NULL AND archived_at IS NULL;
CREATE UNIQUE INDEX products_business_barcode_unique
    ON products (business_id, barcode) WHERE barcode IS NOT NULL AND archived_at IS NULL;
CREATE INDEX products_business_name_idx ON products (business_id, lower(name))
    WHERE archived_at IS NULL;

CREATE TABLE parties (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    party_type VARCHAR(20) NOT NULL CHECK (party_type IN ('customer', 'supplier', 'both')),
    name VARCHAR(200) NOT NULL,
    email VARCHAR(320),
    phone VARCHAR(32),
    gstin VARCHAR(15),
    billing_address JSONB NOT NULL DEFAULT '{}'::jsonb,
    shipping_address JSONB NOT NULL DEFAULT '{}'::jsonb,
    opening_balance NUMERIC(19, 4) NOT NULL DEFAULT 0,
    opening_balance_type VARCHAR(10) CHECK (opening_balance_type IN ('receivable', 'payable')),
    opening_balance_date DATE,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at TIMESTAMPTZ,
    UNIQUE (id, business_id),
    CONSTRAINT parties_gstin_format CHECK (gstin IS NULL OR gstin ~ '^[0-9A-Z]{15}$'),
    CONSTRAINT parties_opening_balance_consistency CHECK (
        (opening_balance = 0 AND opening_balance_type IS NULL)
        OR (opening_balance <> 0 AND opening_balance_type IS NOT NULL)
    )
);

CREATE INDEX parties_business_name_idx ON parties (business_id, lower(name))
    WHERE archived_at IS NULL;

CREATE TABLE warehouses (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    branch_id UUID NOT NULL,
    name VARCHAR(120) NOT NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at TIMESTAMPTZ,
    UNIQUE (id, business_id),
    CONSTRAINT warehouses_branch_business_fk
        FOREIGN KEY (branch_id, business_id) REFERENCES branches(id, business_id),
    UNIQUE (business_id, branch_id, name)
);

CREATE TABLE sales_invoices (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    branch_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    invoice_number VARCHAR(50),
    financial_year VARCHAR(9) NOT NULL,
    invoice_date DATE NOT NULL,
    due_date DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'draft'
        CHECK (status IN ('draft', 'posted', 'partially_paid', 'paid', 'cancelled', 'reversed')),
    currency_code CHAR(3) NOT NULL DEFAULT 'INR',
    subtotal NUMERIC(19, 4) NOT NULL DEFAULT 0,
    discount_total NUMERIC(19, 4) NOT NULL DEFAULT 0,
    taxable_total NUMERIC(19, 4) NOT NULL DEFAULT 0,
    tax_total NUMERIC(19, 4) NOT NULL DEFAULT 0,
    grand_total NUMERIC(19, 4) NOT NULL DEFAULT 0,
    amount_paid NUMERIC(19, 4) NOT NULL DEFAULT 0,
    tax_snapshot JSONB NOT NULL DEFAULT '{}'::jsonb,
    notes TEXT,
    created_by UUID NOT NULL REFERENCES app_users(id),
    posted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at TIMESTAMPTZ,
    UNIQUE (id, business_id),
    CONSTRAINT sales_invoices_branch_business_fk
        FOREIGN KEY (branch_id, business_id) REFERENCES branches(id, business_id),
    CONSTRAINT sales_invoices_customer_business_fk
        FOREIGN KEY (customer_id, business_id) REFERENCES parties(id, business_id),
    CONSTRAINT sales_invoice_amounts_nonnegative CHECK (
        subtotal >= 0 AND discount_total >= 0 AND taxable_total >= 0
        AND tax_total >= 0 AND grand_total >= 0 AND amount_paid >= 0
    ),
    CONSTRAINT sales_invoice_paid_lte_total CHECK (amount_paid <= grand_total)
);

CREATE UNIQUE INDEX sales_invoice_number_unique
    ON sales_invoices (business_id, branch_id, financial_year, invoice_number)
    WHERE invoice_number IS NOT NULL AND archived_at IS NULL;
CREATE INDEX sales_invoice_customer_date_idx
    ON sales_invoices (business_id, customer_id, invoice_date, status);
CREATE INDEX sales_invoice_business_date_idx
    ON sales_invoices (business_id, invoice_date, status);

CREATE TABLE sales_invoice_lines (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    invoice_id UUID NOT NULL,
    product_id UUID,
    description VARCHAR(500) NOT NULL,
    sku_snapshot VARCHAR(80),
    quantity NUMERIC(19, 6) NOT NULL CHECK (quantity > 0),
    unit_price NUMERIC(19, 4) NOT NULL CHECK (unit_price >= 0),
    discount_amount NUMERIC(19, 4) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    tax_rate NUMERIC(7, 4) NOT NULL DEFAULT 0 CHECK (tax_rate BETWEEN 0 AND 100),
    taxable_amount NUMERIC(19, 4) NOT NULL CHECK (taxable_amount >= 0),
    tax_amount NUMERIC(19, 4) NOT NULL CHECK (tax_amount >= 0),
    line_total NUMERIC(19, 4) NOT NULL CHECK (line_total >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT sales_lines_invoice_business_fk
        FOREIGN KEY (invoice_id, business_id) REFERENCES sales_invoices(id, business_id),
    CONSTRAINT sales_lines_product_business_fk
        FOREIGN KEY (product_id, business_id) REFERENCES products(id, business_id)
);

CREATE TABLE purchase_invoices (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    branch_id UUID NOT NULL,
    supplier_id UUID NOT NULL,
    supplier_reference VARCHAR(100),
    purchase_date DATE NOT NULL,
    due_date DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'draft'
        CHECK (status IN ('draft', 'posted', 'partially_paid', 'paid', 'cancelled', 'reversed')),
    currency_code CHAR(3) NOT NULL DEFAULT 'INR',
    subtotal NUMERIC(19, 4) NOT NULL DEFAULT 0,
    discount_total NUMERIC(19, 4) NOT NULL DEFAULT 0,
    taxable_total NUMERIC(19, 4) NOT NULL DEFAULT 0,
    tax_total NUMERIC(19, 4) NOT NULL DEFAULT 0,
    grand_total NUMERIC(19, 4) NOT NULL DEFAULT 0,
    amount_paid NUMERIC(19, 4) NOT NULL DEFAULT 0,
    tax_snapshot JSONB NOT NULL DEFAULT '{}'::jsonb,
    notes TEXT,
    created_by UUID NOT NULL REFERENCES app_users(id),
    posted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    archived_at TIMESTAMPTZ,
    UNIQUE (id, business_id),
    CONSTRAINT purchase_invoices_branch_business_fk
        FOREIGN KEY (branch_id, business_id) REFERENCES branches(id, business_id),
    CONSTRAINT purchase_invoices_supplier_business_fk
        FOREIGN KEY (supplier_id, business_id) REFERENCES parties(id, business_id),
    CONSTRAINT purchase_invoice_amounts_nonnegative CHECK (
        subtotal >= 0 AND discount_total >= 0 AND taxable_total >= 0
        AND tax_total >= 0 AND grand_total >= 0 AND amount_paid >= 0
    ),
    CONSTRAINT purchase_invoice_paid_lte_total CHECK (amount_paid <= grand_total)
);

CREATE INDEX purchase_invoice_supplier_date_idx
    ON purchase_invoices (business_id, supplier_id, purchase_date, status);

CREATE TABLE purchase_invoice_lines (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    purchase_invoice_id UUID NOT NULL,
    product_id UUID NOT NULL,
    description VARCHAR(500) NOT NULL,
    sku_snapshot VARCHAR(80),
    quantity NUMERIC(19, 6) NOT NULL CHECK (quantity > 0),
    unit_cost NUMERIC(19, 4) NOT NULL CHECK (unit_cost >= 0),
    discount_amount NUMERIC(19, 4) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    tax_rate NUMERIC(7, 4) NOT NULL DEFAULT 0 CHECK (tax_rate BETWEEN 0 AND 100),
    taxable_amount NUMERIC(19, 4) NOT NULL CHECK (taxable_amount >= 0),
    tax_amount NUMERIC(19, 4) NOT NULL CHECK (tax_amount >= 0),
    line_total NUMERIC(19, 4) NOT NULL CHECK (line_total >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT purchase_lines_invoice_business_fk
        FOREIGN KEY (purchase_invoice_id, business_id) REFERENCES purchase_invoices(id, business_id),
    CONSTRAINT purchase_lines_product_business_fk
        FOREIGN KEY (product_id, business_id) REFERENCES products(id, business_id)
);

CREATE TABLE stock_balances (
    business_id UUID NOT NULL REFERENCES businesses(id),
    warehouse_id UUID NOT NULL,
    product_id UUID NOT NULL,
    quantity NUMERIC(19, 6) NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (business_id, warehouse_id, product_id),
    CONSTRAINT stock_balance_warehouse_business_fk
        FOREIGN KEY (warehouse_id, business_id) REFERENCES warehouses(id, business_id),
    CONSTRAINT stock_balance_product_business_fk
        FOREIGN KEY (product_id, business_id) REFERENCES products(id, business_id)
);

CREATE TABLE stock_movements (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    warehouse_id UUID NOT NULL,
    product_id UUID NOT NULL,
    movement_type VARCHAR(30) NOT NULL
        CHECK (movement_type IN ('opening', 'sale', 'purchase', 'adjustment', 'return', 'transfer_in', 'transfer_out')),
    quantity_delta NUMERIC(19, 6) NOT NULL CHECK (quantity_delta <> 0),
    unit_cost NUMERIC(19, 4),
    source_type VARCHAR(30) NOT NULL,
    source_id UUID NOT NULL,
    reason TEXT,
    created_by UUID NOT NULL REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT stock_movement_warehouse_business_fk
        FOREIGN KEY (warehouse_id, business_id) REFERENCES warehouses(id, business_id),
    CONSTRAINT stock_movement_product_business_fk
        FOREIGN KEY (product_id, business_id) REFERENCES products(id, business_id)
);

CREATE INDEX stock_movement_history_idx
    ON stock_movements (business_id, product_id, warehouse_id, created_at);
CREATE INDEX stock_movement_source_idx
    ON stock_movements (business_id, source_type, source_id);

CREATE TABLE payments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    party_id UUID NOT NULL,
    payment_type VARCHAR(10) NOT NULL CHECK (payment_type IN ('receipt', 'payment')),
    payment_date DATE NOT NULL,
    amount NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency_code CHAR(3) NOT NULL DEFAULT 'INR',
    method VARCHAR(20) NOT NULL
        CHECK (method IN ('cash', 'bank', 'upi_manual', 'credit', 'other')),
    reference VARCHAR(120),
    status VARCHAR(20) NOT NULL DEFAULT 'posted'
        CHECK (status IN ('draft', 'posted', 'reversed')),
    notes TEXT,
    created_by UUID NOT NULL REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT payments_party_business_fk
        FOREIGN KEY (party_id, business_id) REFERENCES parties(id, business_id),
    UNIQUE (id, business_id)
);

CREATE UNIQUE INDEX payments_reference_unique
    ON payments (business_id, reference) WHERE reference IS NOT NULL;
CREATE INDEX payments_party_date_idx ON payments (business_id, party_id, payment_date);

CREATE TABLE payment_allocations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    payment_id UUID NOT NULL,
    sales_invoice_id UUID,
    purchase_invoice_id UUID,
    allocated_amount NUMERIC(19, 4) NOT NULL CHECK (allocated_amount > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT allocation_exactly_one_invoice CHECK (
        (sales_invoice_id IS NOT NULL AND purchase_invoice_id IS NULL)
        OR (sales_invoice_id IS NULL AND purchase_invoice_id IS NOT NULL)
    ),
    CONSTRAINT allocation_payment_business_fk
        FOREIGN KEY (payment_id, business_id) REFERENCES payments(id, business_id),
    CONSTRAINT allocation_sales_invoice_business_fk
        FOREIGN KEY (sales_invoice_id, business_id) REFERENCES sales_invoices(id, business_id),
    CONSTRAINT allocation_purchase_invoice_business_fk
        FOREIGN KEY (purchase_invoice_id, business_id) REFERENCES purchase_invoices(id, business_id)
);

CREATE TABLE accounts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    code VARCHAR(30) NOT NULL,
    name VARCHAR(160) NOT NULL,
    account_type VARCHAR(20) NOT NULL
        CHECK (account_type IN ('asset', 'liability', 'equity', 'income', 'expense')),
    is_system BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (id, business_id),
    UNIQUE (business_id, code)
);

CREATE TABLE journal_entries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    entry_date DATE NOT NULL,
    source_type VARCHAR(30) NOT NULL,
    source_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'posted'
        CHECK (status IN ('draft', 'posted', 'reversed')),
    description VARCHAR(500),
    reversal_of UUID,
    created_by UUID NOT NULL REFERENCES app_users(id),
    posted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (id, business_id),
    CONSTRAINT journal_reversal_business_fk
        FOREIGN KEY (reversal_of, business_id) REFERENCES journal_entries(id, business_id)
);

CREATE INDEX journal_source_idx ON journal_entries (business_id, source_type, source_id);
CREATE INDEX journal_date_idx ON journal_entries (business_id, entry_date, status);

CREATE TABLE journal_lines (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    journal_entry_id UUID NOT NULL,
    account_id UUID NOT NULL,
    party_id UUID,
    debit NUMERIC(19, 4) NOT NULL DEFAULT 0 CHECK (debit >= 0),
    credit NUMERIC(19, 4) NOT NULL DEFAULT 0 CHECK (credit >= 0),
    memo VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT journal_line_one_side CHECK (
        (debit > 0 AND credit = 0) OR (credit > 0 AND debit = 0)
    ),
    CONSTRAINT journal_line_entry_business_fk
        FOREIGN KEY (journal_entry_id, business_id) REFERENCES journal_entries(id, business_id),
    CONSTRAINT journal_line_account_business_fk
        FOREIGN KEY (account_id, business_id) REFERENCES accounts(id, business_id),
    CONSTRAINT journal_line_party_business_fk
        FOREIGN KEY (party_id, business_id) REFERENCES parties(id, business_id)
);

CREATE INDEX journal_lines_entry_idx ON journal_lines (business_id, journal_entry_id);
CREATE INDEX journal_lines_account_idx ON journal_lines (business_id, account_id);

CREATE TABLE idempotency_keys (
    business_id UUID NOT NULL REFERENCES businesses(id),
    operation VARCHAR(80) NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL,
    request_hash VARCHAR(128) NOT NULL,
    response_status SMALLINT,
    response_body JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ,
    PRIMARY KEY (business_id, operation, idempotency_key)
);

CREATE TABLE audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID REFERENCES businesses(id),
    actor_user_id UUID REFERENCES app_users(id),
    action VARCHAR(100) NOT NULL,
    entity_type VARCHAR(80) NOT NULL,
    entity_id UUID,
    result VARCHAR(20) NOT NULL CHECK (result IN ('success', 'failure')),
    correlation_id VARCHAR(100),
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX audit_logs_business_created_idx ON audit_logs (business_id, created_at DESC);
CREATE INDEX audit_logs_entity_idx ON audit_logs (business_id, entity_type, entity_id);
