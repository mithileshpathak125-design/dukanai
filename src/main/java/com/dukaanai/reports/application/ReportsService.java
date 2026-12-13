package com.dukaanai.reports.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class ReportsService {

    private final JdbcClient jdbcClient;

    public ReportsService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Dashboard dashboard(UUID businessId, LocalDate fromDate, LocalDate toDate) {
        LocalDate[] dates = period(fromDate, toDate);
        return new Dashboard(
                dates[0],
                dates[1],
                invoiceTotals(businessId, dates[0], dates[1], false),
                invoiceTotals(businessId, dates[0], dates[1], true),
                receivables(businessId).stream().map(PartyBalance::outstanding).reduce(BigDecimal.ZERO, BigDecimal::add),
                payables(businessId).stream().map(PartyBalance::outstanding).reduce(BigDecimal.ZERO, BigDecimal::add),
                stock(businessId).stream().filter(item -> item.quantity().signum() > 0).count());
    }

    public InvoiceTotals sales(UUID businessId, LocalDate fromDate, LocalDate toDate) {
        LocalDate[] dates = period(fromDate, toDate);
        return invoiceTotals(businessId, dates[0], dates[1], false);
    }

    public InvoiceTotals purchases(UUID businessId, LocalDate fromDate, LocalDate toDate) {
        LocalDate[] dates = period(fromDate, toDate);
        return invoiceTotals(businessId, dates[0], dates[1], true);
    }

    public List<PartyBalance> receivables(UUID businessId) {
        return partyBalances(businessId, false);
    }

    public List<PartyBalance> payables(UUID businessId) {
        return partyBalances(businessId, true);
    }

    public List<StockBalance> stock(UUID businessId) {
        return jdbcClient.sql("""
                        SELECT p.id AS product_id, p.sku, p.name AS product_name,
                               w.id AS warehouse_id, w.name AS warehouse_name,
                               COALESCE(sb.quantity, 0) AS quantity
                        FROM products p
                        JOIN warehouses w ON w.business_id = p.business_id AND w.archived_at IS NULL
                        LEFT JOIN stock_balances sb
                          ON sb.business_id = p.business_id
                         AND sb.product_id = p.id AND sb.warehouse_id = w.id
                        WHERE p.business_id = :businessId AND p.product_type = 'stock'
                          AND p.archived_at IS NULL
                        ORDER BY p.name, w.name
                        """)
                .param("businessId", businessId)
                .query((rs, row) -> new StockBalance(
                        rs.getObject("product_id", UUID.class),
                        rs.getString("sku"),
                        rs.getString("product_name"),
                        rs.getObject("warehouse_id", UUID.class),
                        rs.getString("warehouse_name"),
                        rs.getBigDecimal("quantity")))
                .list();
    }

    private InvoiceTotals invoiceTotals(UUID businessId, LocalDate from, LocalDate to, boolean purchase) {
        String table = purchase ? "purchase_invoices" : "sales_invoices";
        String dateColumn = purchase ? "purchase_date" : "invoice_date";
        return jdbcClient.sql("""
                        SELECT COUNT(*) AS invoice_count,
                               COALESCE(SUM(subtotal), 0) AS subtotal,
                               COALESCE(SUM(tax_total), 0) AS tax_total,
                               COALESCE(SUM(grand_total), 0) AS grand_total,
                               COALESCE(SUM(amount_paid), 0) AS amount_paid,
                               COALESCE(SUM(grand_total - amount_paid), 0) AS outstanding
                        FROM %s
                        WHERE business_id = :businessId AND %s BETWEEN :fromDate AND :toDate
                          AND status IN ('posted', 'partially_paid', 'paid') AND archived_at IS NULL
                        """.formatted(table, dateColumn))
                .param("businessId", businessId)
                .param("fromDate", from)
                .param("toDate", to)
                .query((rs, row) -> new InvoiceTotals(
                        rs.getLong("invoice_count"),
                        rs.getBigDecimal("subtotal"),
                        rs.getBigDecimal("tax_total"),
                        rs.getBigDecimal("grand_total"),
                        rs.getBigDecimal("amount_paid"),
                        rs.getBigDecimal("outstanding")))
                .single();
    }

    private List<PartyBalance> partyBalances(UUID businessId, boolean payable) {
        String table = payable ? "purchase_invoices" : "sales_invoices";
        String partyColumn = payable ? "supplier_id" : "customer_id";
        return jdbcClient.sql("""
                        SELECT p.id AS party_id, p.name AS party_name,
                               COUNT(i.id) AS invoice_count,
                               SUM(i.grand_total - i.amount_paid) AS outstanding
                        FROM %s i
                        JOIN parties p ON p.id = i.%s AND p.business_id = i.business_id
                        WHERE i.business_id = :businessId
                          AND i.status IN ('posted', 'partially_paid')
                          AND i.archived_at IS NULL
                          AND i.grand_total > i.amount_paid
                        GROUP BY p.id, p.name
                        ORDER BY outstanding DESC, p.name
                        LIMIT 500
                        """.formatted(table, partyColumn))
                .param("businessId", businessId)
                .query((rs, row) -> new PartyBalance(
                        rs.getObject("party_id", UUID.class),
                        rs.getString("party_name"),
                        rs.getLong("invoice_count"),
                        rs.getBigDecimal("outstanding")))
                .list();
    }

    private LocalDate[] period(LocalDate fromDate, LocalDate toDate) {
        LocalDate today = LocalDate.now();
        LocalDate from = fromDate == null ? today.withDayOfMonth(1) : fromDate;
        LocalDate to = toDate == null ? today : toDate;
        if (from.isAfter(to)) {
            throw new InvalidReportRequestException("fromDate cannot be after toDate.");
        }
        return new LocalDate[] {from, to};
    }

    public record Dashboard(
            LocalDate fromDate,
            LocalDate toDate,
            InvoiceTotals sales,
            InvoiceTotals purchases,
            BigDecimal receivables,
            BigDecimal payables,
            long stockLinesInStock) {
    }

    public record InvoiceTotals(
            long invoiceCount,
            BigDecimal subtotal,
            BigDecimal taxTotal,
            BigDecimal grandTotal,
            BigDecimal amountPaid,
            BigDecimal outstanding) {
    }

    public record PartyBalance(UUID partyId, String partyName, long invoiceCount, BigDecimal outstanding) {
    }

    public record StockBalance(
            UUID productId,
            String sku,
            String productName,
            UUID warehouseId,
            String warehouseName,
            BigDecimal quantity) {
    }
}
