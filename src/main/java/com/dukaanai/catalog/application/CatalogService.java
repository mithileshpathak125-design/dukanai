package com.dukaanai.catalog.application;

import com.dukaanai.catalog.api.CatalogController.PartyRequest;
import com.dukaanai.catalog.api.CatalogController.ProductRequest;
import com.dukaanai.catalog.api.CatalogController.UnitRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CatalogService {

    private final JdbcClient jdbcClient;

    public CatalogService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<Unit> listUnits(UUID businessId) {
        return jdbcClient.sql("""
                        SELECT id, name, abbreviation, decimal_places
                        FROM units
                        WHERE business_id = :businessId AND archived_at IS NULL
                        ORDER BY name
                        """)
                .param("businessId", businessId)
                .query((rs, row) -> new Unit(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getString("abbreviation"),
                        rs.getInt("decimal_places")))
                .list();
    }

    @Transactional
    public Unit createUnit(UUID businessId, UnitRequest request) {
        return jdbcClient.sql("""
                        INSERT INTO units (business_id, name, abbreviation, decimal_places)
                        VALUES (:businessId, :name, :abbreviation, :decimalPlaces)
                        RETURNING id, name, abbreviation, decimal_places
                        """)
                .param("businessId", businessId)
                .param("name", request.name().trim())
                .param("abbreviation", request.abbreviation().trim())
                .param("decimalPlaces", request.decimalPlaces())
                .query((rs, row) -> new Unit(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getString("abbreviation"),
                        rs.getInt("decimal_places")))
                .single();
    }

    public List<Category> listCategories(UUID businessId) {
        return jdbcClient.sql("""
                        SELECT id, name
                        FROM product_categories
                        WHERE business_id = :businessId AND archived_at IS NULL
                        ORDER BY name
                        """)
                .param("businessId", businessId)
                .query((rs, row) -> new Category(
                        rs.getObject("id", UUID.class),
                        rs.getString("name")))
                .list();
    }

    @Transactional
    public Category createCategory(UUID businessId, String name) {
        return jdbcClient.sql("""
                        INSERT INTO product_categories (business_id, name)
                        VALUES (:businessId, :name)
                        RETURNING id, name
                        """)
                .param("businessId", businessId)
                .param("name", name.trim())
                .query((rs, row) -> new Category(
                        rs.getObject("id", UUID.class),
                        rs.getString("name")))
                .single();
    }

    public List<Product> listProducts(UUID businessId, String search) {
        String query = normalizeSearch(search);
        return jdbcClient.sql("""
                        SELECT p.id, p.category_id, p.unit_id, p.sku, p.barcode, p.name,
                               p.description, p.product_type, p.sale_price, p.purchase_price,
                               p.tax_classification, p.tax_rate, p.is_active
                        FROM products p
                        WHERE p.business_id = :businessId
                          AND p.archived_at IS NULL
                          AND (:search = '' OR p.name ILIKE :pattern OR p.sku ILIKE :pattern)
                        ORDER BY p.name
                        LIMIT 200
                        """)
                .param("businessId", businessId)
                .param("search", query == null ? "" : query)
                .param("pattern", query == null ? null : "%" + query + "%")
                .query((rs, row) -> mapProduct(rs))
                .list();
    }

    @Transactional
    public Product createProduct(UUID businessId, ProductRequest request) {
        return saveProduct(businessId, null, request);
    }

    @Transactional
    public Product updateProduct(UUID businessId, UUID productId, ProductRequest request) {
        return saveProduct(businessId, productId, request);
    }

    @Transactional
    public void archiveProduct(UUID businessId, UUID productId) {
        int updated = jdbcClient.sql("""
                        UPDATE products SET archived_at = now(), updated_at = now()
                        WHERE id = :id AND business_id = :businessId AND archived_at IS NULL
                        """)
                .param("id", productId)
                .param("businessId", businessId)
                .update();
        if (updated == 0) {
            throw new CatalogResourceNotFoundException("Product was not found.");
        }
    }

    private Product saveProduct(UUID businessId, UUID productId, ProductRequest request) {
        String productType = request.productType() == null
                ? "stock"
                : request.productType().trim().toLowerCase(Locale.ROOT);
        String sql = productId == null
                ? """
                  INSERT INTO products (
                      business_id, category_id, unit_id, sku, barcode, name, description,
                      product_type, sale_price, purchase_price, tax_classification, tax_rate
                  ) VALUES (
                      :businessId, :categoryId, :unitId, :sku, :barcode, :name, :description,
                      :productType, :salePrice, :purchasePrice, :taxClassification, :taxRate
                  )
                  RETURNING id, category_id, unit_id, sku, barcode, name, description,
                            product_type, sale_price, purchase_price, tax_classification, tax_rate, is_active
                  """
                : """
                  UPDATE products SET
                      category_id = :categoryId, unit_id = :unitId, sku = :sku, barcode = :barcode,
                      name = :name, description = :description, product_type = :productType,
                      sale_price = :salePrice, purchase_price = :purchasePrice,
                      tax_classification = :taxClassification, tax_rate = :taxRate, updated_at = now()
                  WHERE id = :id AND business_id = :businessId AND archived_at IS NULL
                  RETURNING id, category_id, unit_id, sku, barcode, name, description,
                            product_type, sale_price, purchase_price, tax_classification, tax_rate, is_active
                  """;

        var spec = jdbcClient.sql(sql)
                .param("businessId", businessId)
                .param("categoryId", request.categoryId())
                .param("unitId", request.unitId())
                .param("sku", normalize(request.sku()))
                .param("barcode", normalize(request.barcode()))
                .param("name", request.name().trim())
                .param("description", normalize(request.description()))
                .param("productType", productType)
                .param("salePrice", money(request.salePrice()))
                .param("purchasePrice", money(request.purchasePrice()))
                .param("taxClassification", normalize(request.taxClassification()))
                .param("taxRate", money(request.taxRate()));
        if (productId != null) {
            spec = spec.param("id", productId);
        }
        return spec.query((rs, row) -> mapProduct(rs))
                .optional()
                .orElseThrow(() -> new CatalogResourceNotFoundException("Product was not found."));
    }

    public List<Party> listParties(UUID businessId, String type, String search) {
        String normalizedType = type == null || type.isBlank()
                ? null
                : type.trim().toLowerCase(Locale.ROOT);
        if (normalizedType != null
                && !List.of("customer", "supplier", "both").contains(normalizedType)) {
            throw new InvalidCatalogRequestException("type must be customer, supplier, or both.");
        }
        String query = normalizeSearch(search);
        return jdbcClient.sql("""
                        SELECT id, party_type, name, email, phone, gstin, opening_balance,
                               opening_balance_type, opening_balance_date, notes
                        FROM parties
                        WHERE business_id = :businessId
                          AND archived_at IS NULL
                          AND (CAST(:type AS VARCHAR) IS NULL OR party_type = :type OR party_type = 'both')
                          AND (:search = '' OR name ILIKE :pattern OR email ILIKE :pattern OR phone ILIKE :pattern)
                        ORDER BY name
                        LIMIT 200
                        """)
                .param("businessId", businessId)
                .param("type", normalizedType)
                .param("search", query == null ? "" : query)
                .param("pattern", query == null ? null : "%" + query + "%")
                .query((rs, row) -> mapParty(rs))
                .list();
    }

    @Transactional
    public Party createParty(UUID businessId, PartyRequest request) {
        validateOpeningBalance(request);
        return saveParty(businessId, null, request);
    }

    @Transactional
    public Party updateParty(UUID businessId, UUID partyId, PartyRequest request) {
        validateOpeningBalance(request);
        return saveParty(businessId, partyId, request);
    }

    @Transactional
    public void archiveParty(UUID businessId, UUID partyId) {
        int updated = jdbcClient.sql("""
                        UPDATE parties SET archived_at = now(), updated_at = now()
                        WHERE id = :id AND business_id = :businessId AND archived_at IS NULL
                        """)
                .param("id", partyId)
                .param("businessId", businessId)
                .update();
        if (updated == 0) {
            throw new CatalogResourceNotFoundException("Party was not found.");
        }
    }

    private Party saveParty(UUID businessId, UUID partyId, PartyRequest request) {
        String partyType = request.partyType().trim().toLowerCase(Locale.ROOT);
        BigDecimal openingBalance = request.openingBalance() == null
                ? BigDecimal.ZERO
                : money(request.openingBalance());
        String balanceType = openingBalance.signum() == 0
                ? null
                : request.openingBalanceType().trim().toLowerCase(Locale.ROOT);
        String sql = partyId == null
                ? """
                  INSERT INTO parties (
                      business_id, party_type, name, email, phone, gstin, opening_balance,
                      opening_balance_type, opening_balance_date, notes
                  ) VALUES (
                      :businessId, :partyType, :name, :email, :phone, :gstin, :openingBalance,
                      :openingBalanceType, :openingBalanceDate, :notes
                  )
                  RETURNING id, party_type, name, email, phone, gstin, opening_balance,
                            opening_balance_type, opening_balance_date, notes
                  """
                : """
                  UPDATE parties SET
                      party_type = :partyType, name = :name, email = :email, phone = :phone,
                      gstin = :gstin, opening_balance = :openingBalance,
                      opening_balance_type = :openingBalanceType,
                      opening_balance_date = :openingBalanceDate, notes = :notes, updated_at = now()
                  WHERE id = :id AND business_id = :businessId AND archived_at IS NULL
                  RETURNING id, party_type, name, email, phone, gstin, opening_balance,
                            opening_balance_type, opening_balance_date, notes
                  """;
        var spec = jdbcClient.sql(sql)
                .param("businessId", businessId)
                .param("partyType", partyType)
                .param("name", request.name().trim())
                .param("email", normalize(request.email()))
                .param("phone", normalize(request.phone()))
                .param("gstin", normalize(request.gstin()))
                .param("openingBalance", openingBalance)
                .param("openingBalanceType", balanceType)
                .param("openingBalanceDate", request.openingBalanceDate())
                .param("notes", normalize(request.notes()));
        if (partyId != null) {
            spec = spec.param("id", partyId);
        }
        return spec.query((rs, row) -> mapParty(rs))
                .optional()
                .orElseThrow(() -> new CatalogResourceNotFoundException("Party was not found."));
    }

    private void validateOpeningBalance(PartyRequest request) {
        BigDecimal balance = request.openingBalance() == null
                ? BigDecimal.ZERO
                : request.openingBalance();
        if (balance.signum() != 0 && request.openingBalanceType() == null) {
            throw new InvalidCatalogRequestException(
                    "openingBalanceType is required when openingBalance is not zero.");
        }
    }

    private Product mapProduct(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Product(
                rs.getObject("id", UUID.class),
                rs.getObject("category_id", UUID.class),
                rs.getObject("unit_id", UUID.class),
                rs.getString("sku"),
                rs.getString("barcode"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("product_type"),
                rs.getBigDecimal("sale_price"),
                rs.getBigDecimal("purchase_price"),
                rs.getString("tax_classification"),
                rs.getBigDecimal("tax_rate"),
                rs.getBoolean("is_active"));
    }

    private Party mapParty(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Party(
                rs.getObject("id", UUID.class),
                rs.getString("party_type"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getString("phone"),
                rs.getString("gstin"),
                rs.getBigDecimal("opening_balance"),
                rs.getString("opening_balance_type"),
                rs.getObject("opening_balance_date", java.time.LocalDate.class),
                rs.getString("notes"));
    }

    private BigDecimal money(BigDecimal amount) {
        return amount.setScale(4, java.math.RoundingMode.HALF_UP);
    }

    private String normalizeSearch(String search) {
        return search == null || search.isBlank() ? null : search.trim();
    }

    private String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record Unit(UUID id, String name, String abbreviation, int decimalPlaces) {
    }

    public record Category(UUID id, String name) {
    }

    public record Product(
            UUID id,
            UUID categoryId,
            UUID unitId,
            String sku,
            String barcode,
            String name,
            String description,
            String productType,
            BigDecimal salePrice,
            BigDecimal purchasePrice,
            String taxClassification,
            BigDecimal taxRate,
            boolean active) {
    }

    public record Party(
            UUID id,
            String partyType,
            String name,
            String email,
            String phone,
            String gstin,
            BigDecimal openingBalance,
            String openingBalanceType,
            java.time.LocalDate openingBalanceDate,
            String notes) {
    }
}
