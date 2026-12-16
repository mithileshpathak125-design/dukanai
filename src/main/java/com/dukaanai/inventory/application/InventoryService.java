package com.dukaanai.inventory.application;

import com.dukaanai.inventory.api.InventoryController.StockAdjustmentRequest;
import com.dukaanai.security.AuthenticatedBusinessUser;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {

    private final JdbcClient jdbcClient;

    public InventoryService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<StockItem> stockOnHand(UUID businessId) {
        return jdbcClient.sql("""
                        SELECT p.id AS product_id, p.sku, p.name AS product_name,
                               w.id AS warehouse_id, w.name AS warehouse_name,
                               COALESCE(sb.quantity, 0) AS quantity
                        FROM products p
                        CROSS JOIN warehouses w
                        LEFT JOIN stock_balances sb
                          ON sb.business_id = p.business_id
                         AND sb.product_id = p.id
                         AND sb.warehouse_id = w.id
                        WHERE p.business_id = :businessId AND w.business_id = :businessId
                          AND p.product_type = 'stock'
                          AND p.archived_at IS NULL AND w.archived_at IS NULL
                        ORDER BY p.name, w.name
                        """)
                .param("businessId", businessId)
                .query((rs, row) -> new StockItem(
                        rs.getObject("product_id", UUID.class),
                        rs.getString("sku"),
                        rs.getString("product_name"),
                        rs.getObject("warehouse_id", UUID.class),
                        rs.getString("warehouse_name"),
                        rs.getBigDecimal("quantity")))
                .list();
    }

    public List<StockMovement> movements(UUID businessId, UUID productId) {
        return jdbcClient.sql("""
                        SELECT id, warehouse_id, product_id, movement_type, quantity_delta,
                               unit_cost, source_type, source_id, reason, created_at
                        FROM stock_movements
                        WHERE business_id = :businessId AND product_id = :productId
                        ORDER BY created_at DESC
                        LIMIT 500
                        """)
                .param("businessId", businessId)
                .param("productId", productId)
                .query((rs, row) -> new StockMovement(
                        rs.getObject("id", UUID.class),
                        rs.getObject("warehouse_id", UUID.class),
                        rs.getObject("product_id", UUID.class),
                        rs.getString("movement_type"),
                        rs.getBigDecimal("quantity_delta"),
                        rs.getBigDecimal("unit_cost"),
                        rs.getString("source_type"),
                        rs.getObject("source_id", UUID.class),
                        rs.getString("reason"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    @Transactional
    public StockMovement adjust(AuthenticatedBusinessUser user, StockAdjustmentRequest request) {
        UUID warehouseId = jdbcClient.sql("""
                        SELECT id FROM warehouses
                        WHERE id = :warehouseId AND business_id = :businessId AND archived_at IS NULL
                        """)
                .param("warehouseId", request.warehouseId())
                .param("businessId", user.businessId())
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new InventoryResourceNotFoundException("Warehouse was not found."));
        UUID productId = jdbcClient.sql("""
                        SELECT id FROM products
                        WHERE id = :productId AND business_id = :businessId AND archived_at IS NULL
                          AND product_type = 'stock'
                        """)
                .param("productId", request.productId())
                .param("businessId", user.businessId())
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new InventoryResourceNotFoundException("Stock product was not found."));

        jdbcClient.sql("""
                        INSERT INTO stock_balances (business_id, warehouse_id, product_id, quantity)
                        VALUES (:businessId, :warehouseId, :productId, 0)
                        ON CONFLICT (business_id, warehouse_id, product_id) DO NOTHING
                        """)
                .param("businessId", user.businessId())
                .param("warehouseId", warehouseId)
                .param("productId", productId)
                .update();
        BigDecimal current = jdbcClient.sql("""
                        SELECT quantity FROM stock_balances
                        WHERE business_id = :businessId AND warehouse_id = :warehouseId AND product_id = :productId
                        FOR UPDATE
                        """)
                .param("businessId", user.businessId())
                .param("warehouseId", warehouseId)
                .param("productId", productId)
                .query(BigDecimal.class)
                .single();
        if (current.add(request.quantityDelta()).signum() < 0) {
            throw new InvalidInventoryRequestException("Stock adjustment cannot make the quantity negative.");
        }

        UUID adjustmentId = jdbcClient.sql("""
                        INSERT INTO stock_adjustments (
                            business_id, warehouse_id, product_id, quantity_delta, reason, created_by
                        ) VALUES (:businessId, :warehouseId, :productId, :delta, :reason, :createdBy)
                        RETURNING id
                        """)
                .param("businessId", user.businessId())
                .param("warehouseId", warehouseId)
                .param("productId", productId)
                .param("delta", request.quantityDelta())
                .param("reason", request.reason().trim())
                .param("createdBy", user.userId())
                .query(UUID.class)
                .single();
        jdbcClient.sql("""
                        UPDATE stock_balances SET quantity = quantity + :delta, updated_at = now()
                        WHERE business_id = :businessId AND warehouse_id = :warehouseId AND product_id = :productId
                        """)
                .param("delta", request.quantityDelta())
                .param("businessId", user.businessId())
                .param("warehouseId", warehouseId)
                .param("productId", productId)
                .update();
        UUID movementId = jdbcClient.sql("""
                        INSERT INTO stock_movements (
                            business_id, warehouse_id, product_id, movement_type, quantity_delta,
                            source_type, source_id, reason, created_by
                        ) VALUES (
                            :businessId, :warehouseId, :productId, 'adjustment', :delta,
                            'stock_adjustment', :sourceId, :reason, :createdBy
                        )
                        RETURNING id
                        """)
                .param("businessId", user.businessId())
                .param("warehouseId", warehouseId)
                .param("productId", productId)
                .param("delta", request.quantityDelta())
                .param("sourceId", adjustmentId)
                .param("reason", request.reason().trim())
                .param("createdBy", user.userId())
                .query(UUID.class)
                .single();
        jdbcClient.sql("""
                        INSERT INTO audit_logs (
                            business_id, actor_user_id, action, entity_type, entity_id, result, details
                        ) VALUES (
                            :businessId, :userId, 'inventory.adjusted', 'stock_adjustment', :adjustmentId,
                            'success', jsonb_build_object(
                                'productId', :productId,
                                'warehouseId', :warehouseId,
                                'quantityDelta', :delta,
                                'reason', :reason
                            )
                        )
                        """)
                .param("businessId", user.businessId())
                .param("userId", user.userId())
                .param("adjustmentId", adjustmentId)
                .param("productId", productId)
                .param("warehouseId", warehouseId)
                .param("delta", request.quantityDelta())
                .param("reason", request.reason().trim())
                .update();
        return new StockMovement(
                movementId,
                warehouseId,
                productId,
                "adjustment",
                request.quantityDelta(),
                null,
                "stock_adjustment",
                adjustmentId,
                request.reason().trim(),
                OffsetDateTime.now().toInstant());
    }

    public List<com.dukaanai.inventory.api.InventoryController.Warehouse> warehouses(UUID businessId) {
        return jdbcClient.sql("""
                        SELECT id, branch_id, name, is_default
                        FROM warehouses
                        WHERE business_id = :businessId AND archived_at IS NULL
                        ORDER BY name
                        """)
                .param("businessId", businessId)
                .query((rs, row) -> new com.dukaanai.inventory.api.InventoryController.Warehouse(
                        rs.getObject("id", UUID.class),
                        rs.getObject("branch_id", UUID.class),
                        rs.getString("name"),
                        rs.getBoolean("is_default")))
                .list();
    }

    public record StockItem(
            UUID productId,
            String sku,
            String productName,
            UUID warehouseId,
            String warehouseName,
            BigDecimal quantity) {
    }

    public record StockMovement(
            UUID id,
            UUID warehouseId,
            UUID productId,
            String movementType,
            BigDecimal quantityDelta,
            BigDecimal unitCost,
            String sourceType,
            UUID sourceId,
            String reason,
            java.time.Instant createdAt) {
    }
}
