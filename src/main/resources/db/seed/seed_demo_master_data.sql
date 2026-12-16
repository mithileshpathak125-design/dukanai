-- Replace this UUID with the active business ID before running the script.
BEGIN;

CREATE TEMP TABLE seed_target_business (
    business_id UUID PRIMARY KEY
) ON COMMIT DROP;

INSERT INTO pg_temp.seed_target_business (business_id)
VALUES ('REPLACE_WITH_BUSINESS_UUID'::UUID);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM businesses b
        JOIN pg_temp.seed_target_business target ON target.business_id = b.id
        WHERE b.archived_at IS NULL
    ) THEN
        RAISE EXCEPTION 'Target business does not exist or is archived.';
    END IF;
END;
$$;

INSERT INTO branches (business_id, code, name, is_default)
SELECT target.business_id, seed.code, seed.name, FALSE
FROM pg_temp.seed_target_business target
CROSS JOIN (VALUES
    ('DEMO-01', 'Demo Branch 1'),
    ('DEMO-02', 'Demo Branch 2'),
    ('DEMO-03', 'Demo Branch 3'),
    ('DEMO-04', 'Demo Branch 4'),
    ('DEMO-05', 'Demo Branch 5')
) AS seed(code, name)
ON CONFLICT (business_id, code) DO NOTHING;

INSERT INTO product_categories (business_id, name)
SELECT target.business_id, seed.name
FROM pg_temp.seed_target_business target
CROSS JOIN (VALUES
    ('Demo Groceries'),
    ('Demo Dairy'),
    ('Demo Household'),
    ('Demo Snacks'),
    ('Demo Services')
) AS seed(name)
ON CONFLICT (business_id, name) DO NOTHING;

INSERT INTO units (business_id, name, abbreviation, decimal_places)
SELECT target.business_id, seed.name, seed.abbreviation, seed.decimal_places
FROM pg_temp.seed_target_business target
CROSS JOIN (VALUES
    ('Demo Piece', 'dpc', 0),
    ('Demo Kilogram', 'dkg', 3),
    ('Demo Litre', 'dl', 3),
    ('Demo Pack', 'dpk', 0),
    ('Demo Service', 'dsv', 2)
) AS seed(name, abbreviation, decimal_places)
ON CONFLICT (business_id, abbreviation) DO NOTHING;

INSERT INTO warehouses (business_id, branch_id, name, is_default)
SELECT target.business_id, branch.id, seed.warehouse_name, FALSE
FROM pg_temp.seed_target_business target
CROSS JOIN (VALUES
    ('DEMO-01', 'Demo Warehouse 1'),
    ('DEMO-02', 'Demo Warehouse 2'),
    ('DEMO-03', 'Demo Warehouse 3'),
    ('DEMO-04', 'Demo Warehouse 4'),
    ('DEMO-05', 'Demo Warehouse 5')
) AS seed(branch_code, warehouse_name)
JOIN branches branch
  ON branch.business_id = target.business_id
 AND branch.code = seed.branch_code
ON CONFLICT (business_id, branch_id, name) DO NOTHING;

INSERT INTO parties (business_id, party_type, name, email)
SELECT target.business_id, seed.party_type, seed.name, seed.email
FROM pg_temp.seed_target_business target
CROSS JOIN (VALUES
    ('customer', 'Demo Retail Customer 1', 'demo.customer1@example.invalid'),
    ('customer', 'Demo Retail Customer 2', 'demo.customer2@example.invalid'),
    ('supplier', 'Demo Grain Supplier', 'demo.grainsupplier@example.invalid'),
    ('supplier', 'Demo Packaging Supplier', 'demo.packagingsupplier@example.invalid'),
    ('both', 'Demo Wholesale Partner', 'demo.partner@example.invalid')
) AS seed(party_type, name, email)
WHERE NOT EXISTS (
    SELECT 1
    FROM parties existing
    WHERE existing.business_id = target.business_id
      AND existing.party_type = seed.party_type
      AND existing.name = seed.name
      AND existing.archived_at IS NULL
);

INSERT INTO accounts (business_id, code, name, account_type, is_system)
SELECT target.business_id, seed.code, seed.name, seed.account_type, FALSE
FROM pg_temp.seed_target_business target
CROSS JOIN (VALUES
    ('DEMO_EQUIPMENT', 'Demo equipment', 'asset'),
    ('DEMO_OWNER_EQUITY', 'Demo owner equity', 'equity'),
    ('DEMO_OTHER_INCOME', 'Demo other income', 'income'),
    ('DEMO_RENT_EXPENSE', 'Demo rent expense', 'expense'),
    ('DEMO_DELIVERY_EXPENSE', 'Demo delivery expense', 'expense')
) AS seed(code, name, account_type)
ON CONFLICT (business_id, code) DO NOTHING;

INSERT INTO products (
    business_id,
    category_id,
    unit_id,
    sku,
    name,
    product_type,
    sale_price,
    purchase_price,
    tax_rate
)
SELECT target.business_id,
       category.id,
       unit.id,
       seed.sku,
       seed.name,
       seed.product_type,
       seed.sale_price,
       seed.purchase_price,
       seed.tax_rate
FROM pg_temp.seed_target_business target
CROSS JOIN (VALUES
    ('DEMO-RICE-001', 'Demo Rice', 'Demo Groceries', 'dkg', 'stock', 80, 60, 5),
    ('DEMO-MILK-001', 'Demo Milk', 'Demo Dairy', 'dl', 'stock', 60, 45, 5),
    ('DEMO-SOAP-001', 'Demo Soap', 'Demo Household', 'dpc', 'stock', 45, 30, 18),
    ('DEMO-CHIPS-001', 'Demo Chips', 'Demo Snacks', 'dpk', 'stock', 25, 16, 12),
    ('DEMO-DELIVERY-001', 'Demo Delivery Service', 'Demo Services', 'dsv', 'service', 150, 0, 0)
) AS seed(sku, name, category_name, unit_abbreviation, product_type, sale_price, purchase_price, tax_rate)
JOIN product_categories category
  ON category.business_id = target.business_id
 AND category.name = seed.category_name
JOIN units unit
  ON unit.business_id = target.business_id
 AND unit.abbreviation = seed.unit_abbreviation
ON CONFLICT DO NOTHING;

COMMIT;
