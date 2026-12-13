CREATE TABLE stock_adjustments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    warehouse_id UUID NOT NULL,
    product_id UUID NOT NULL,
    quantity_delta NUMERIC(19, 6) NOT NULL CHECK (quantity_delta <> 0),
    reason VARCHAR(500) NOT NULL,
    created_by UUID NOT NULL REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT stock_adjustment_warehouse_business_fk
        FOREIGN KEY (warehouse_id, business_id) REFERENCES warehouses(id, business_id),
    CONSTRAINT stock_adjustment_product_business_fk
        FOREIGN KEY (product_id, business_id) REFERENCES products(id, business_id)
);

CREATE INDEX stock_adjustments_business_created_idx
    ON stock_adjustments (business_id, created_at DESC);
