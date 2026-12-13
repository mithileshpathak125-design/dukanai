package com.dukaanai.transactions.application;

import com.dukaanai.security.AuthenticatedBusinessUser;
import com.dukaanai.transactions.api.InvoiceController.PurchaseInvoiceRequest;
import com.dukaanai.transactions.api.InvoiceController.SalesInvoiceRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InvoiceService {

    private static final int MONEY_SCALE = 4;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private final JdbcClient jdbcClient;

    public InvoiceService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional
    public Invoice createSalesInvoice(AuthenticatedBusinessUser user, SalesInvoiceRequest request) {
        LocalDate invoiceDate = request.invoiceDate() == null ? LocalDate.now() : request.invoiceDate();
        if (request.dueDate() != null && request.dueDate().isBefore(invoiceDate)) {
            throw new InvalidInvoiceRequestException("dueDate cannot be before invoiceDate.");
        }
        requireParty(user.businessId(), request.customerId(), "customer");
        BusinessSettings settings = businessSettings(user.businessId(), invoiceDate);
        UUID branchId = defaultBranch(user.businessId());
        List<CalculatedLine> lines = new ArrayList<>();
        for (var line : request.lines()) {
            Product product = product(user.businessId(), line.productId());
            BigDecimal discount = money(line.discountAmount() == null ? BigDecimal.ZERO : line.discountAmount());
            lines.add(calculateLine(
                    product,
                    line.quantity(),
                    product.salePrice(),
                    product.taxRate(),
                    discount));
        }
        Totals totals = totals(lines);
        UUID invoiceId = jdbcClient.sql("""
                        INSERT INTO sales_invoices (
                            business_id, branch_id, customer_id, financial_year, invoice_date, due_date,
                            currency_code, subtotal, discount_total, taxable_total, tax_total,
                            grand_total, tax_snapshot, notes, created_by
                        ) VALUES (
                            :businessId, :branchId, :customerId, :financialYear, :invoiceDate, :dueDate,
                            :currencyCode, :subtotal, :discountTotal, :taxableTotal, :taxTotal,
                            :grandTotal, CAST(:taxSnapshot AS jsonb), :notes, :createdBy
                        )
                        RETURNING id
                        """)
                .param("businessId", user.businessId())
                .param("branchId", branchId)
                .param("customerId", request.customerId())
                .param("financialYear", settings.financialYear())
                .param("invoiceDate", invoiceDate)
                .param("dueDate", request.dueDate())
                .param("currencyCode", settings.currencyCode())
                .param("subtotal", totals.subtotal())
                .param("discountTotal", totals.discount())
                .param("taxableTotal", totals.taxable())
                .param("taxTotal", totals.tax())
                .param("grandTotal", totals.grand())
                .param("taxSnapshot", "{\"calculation\":\"line tax rate snapshot\",\"rounding\":\"HALF_UP 4 decimals\"}")
                .param("notes", normalize(request.notes()))
                .param("createdBy", user.userId())
                .query(UUID.class)
                .single();

        for (CalculatedLine line : lines) {
            jdbcClient.sql("""
                            INSERT INTO sales_invoice_lines (
                                business_id, invoice_id, product_id, description, sku_snapshot,
                                quantity, unit_price, discount_amount, tax_rate, taxable_amount, tax_amount, line_total
                            ) VALUES (
                                :businessId, :invoiceId, :productId, :description, :sku,
                                :quantity, :unitPrice, :discount, :taxRate, :taxable, :tax, :lineTotal
                            )
                            """)
                    .param("businessId", user.businessId())
                    .param("invoiceId", invoiceId)
                    .param("productId", line.product().id())
                    .param("description", line.product().name())
                    .param("sku", line.product().sku())
                    .param("quantity", line.quantity())
                    .param("unitPrice", line.unitPrice())
                    .param("discount", line.discount())
                    .param("taxRate", line.taxRate())
                    .param("taxable", line.taxable())
                    .param("tax", line.tax())
                    .param("lineTotal", line.total())
                    .update();
        }
        return getInvoice(user.businessId(), invoiceId, "sale");
    }

    @Transactional
    public Invoice createPurchaseInvoice(AuthenticatedBusinessUser user, PurchaseInvoiceRequest request) {
        LocalDate purchaseDate = request.purchaseDate() == null ? LocalDate.now() : request.purchaseDate();
        if (request.dueDate() != null && request.dueDate().isBefore(purchaseDate)) {
            throw new InvalidInvoiceRequestException("dueDate cannot be before purchaseDate.");
        }
        requireParty(user.businessId(), request.supplierId(), "supplier");
        BusinessSettings settings = businessSettings(user.businessId(), purchaseDate);
        UUID branchId = defaultBranch(user.businessId());
        List<CalculatedLine> lines = new ArrayList<>();
        for (var line : request.lines()) {
            Product product = product(user.businessId(), line.productId());
            BigDecimal discount = money(line.discountAmount() == null ? BigDecimal.ZERO : line.discountAmount());
            lines.add(calculateLine(product, line.quantity(), money(line.unitCost()), product.taxRate(), discount));
        }
        Totals totals = totals(lines);
        UUID invoiceId = jdbcClient.sql("""
                        INSERT INTO purchase_invoices (
                            business_id, branch_id, supplier_id, supplier_reference, purchase_date, due_date,
                            currency_code, subtotal, discount_total, taxable_total, tax_total,
                            grand_total, tax_snapshot, notes, created_by
                        ) VALUES (
                            :businessId, :branchId, :supplierId, :reference, :purchaseDate, :dueDate,
                            :currencyCode, :subtotal, :discountTotal, :taxableTotal, :taxTotal,
                            :grandTotal, CAST(:taxSnapshot AS jsonb), :notes, :createdBy
                        )
                        RETURNING id
                        """)
                .param("businessId", user.businessId())
                .param("branchId", branchId)
                .param("supplierId", request.supplierId())
                .param("reference", normalize(request.supplierReference()))
                .param("purchaseDate", purchaseDate)
                .param("dueDate", request.dueDate())
                .param("currencyCode", settings.currencyCode())
                .param("subtotal", totals.subtotal())
                .param("discountTotal", totals.discount())
                .param("taxableTotal", totals.taxable())
                .param("taxTotal", totals.tax())
                .param("grandTotal", totals.grand())
                .param("taxSnapshot", "{\"calculation\":\"line tax rate snapshot\",\"rounding\":\"HALF_UP 4 decimals\"}")
                .param("notes", normalize(request.notes()))
                .param("createdBy", user.userId())
                .query(UUID.class)
                .single();

        for (CalculatedLine line : lines) {
            jdbcClient.sql("""
                            INSERT INTO purchase_invoice_lines (
                                business_id, purchase_invoice_id, product_id, description, sku_snapshot,
                                quantity, unit_cost, discount_amount, tax_rate, taxable_amount, tax_amount, line_total
                            ) VALUES (
                                :businessId, :invoiceId, :productId, :description, :sku,
                                :quantity, :unitCost, :discount, :taxRate, :taxable, :tax, :lineTotal
                            )
                            """)
                    .param("businessId", user.businessId())
                    .param("invoiceId", invoiceId)
                    .param("productId", line.product().id())
                    .param("description", line.product().name())
                    .param("sku", line.product().sku())
                    .param("quantity", line.quantity())
                    .param("unitCost", line.unitPrice())
                    .param("discount", line.discount())
                    .param("taxRate", line.taxRate())
                    .param("taxable", line.taxable())
                    .param("tax", line.tax())
                    .param("lineTotal", line.total())
                    .update();
        }
        return getInvoice(user.businessId(), invoiceId, "purchase");
    }

    @Transactional
    public Invoice postSalesInvoice(AuthenticatedBusinessUser user, UUID invoiceId) {
        Invoice invoice = lockInvoice(user.businessId(), invoiceId, "sale");
        if (!"draft".equals(invoice.status())) {
            return invoice;
        }
        List<InvoiceLine> lines = invoiceLines(user.businessId(), invoiceId, "sale");
        for (InvoiceLine line : lines) {
            Product product = product(user.businessId(), line.productId());
            if ("stock".equals(product.productType())) {
                changeStock(user, invoice, line, -1, "sale");
            }
        }
        String invoiceNumber = assignInvoiceNumber(user.businessId(), invoice);
        createSalesJournal(user, invoice, invoiceNumber);
        jdbcClient.sql("""
                        UPDATE sales_invoices
                        SET status = 'posted', invoice_number = :invoiceNumber, posted_at = now(), updated_at = now()
                        WHERE id = :id AND business_id = :businessId
                        """)
                .param("invoiceNumber", invoiceNumber)
                .param("id", invoiceId)
                .param("businessId", user.businessId())
                .update();
        insertAudit(user.businessId(), user.userId(), "sales.invoice.posted", invoiceId);
        return getInvoice(user.businessId(), invoiceId, "sale");
    }

    @Transactional
    public Invoice postPurchaseInvoice(AuthenticatedBusinessUser user, UUID invoiceId) {
        Invoice invoice = lockInvoice(user.businessId(), invoiceId, "purchase");
        if (!"draft".equals(invoice.status())) {
            return invoice;
        }
        List<InvoiceLine> lines = invoiceLines(user.businessId(), invoiceId, "purchase");
        for (InvoiceLine line : lines) {
            changeStock(user, invoice, line, 1, "purchase");
        }
        createPurchaseJournal(user, invoice);
        jdbcClient.sql("""
                        UPDATE purchase_invoices
                        SET status = 'posted', posted_at = now(), updated_at = now()
                        WHERE id = :id AND business_id = :businessId
                        """)
                .param("id", invoiceId)
                .param("businessId", user.businessId())
                .update();
        insertAudit(user.businessId(), user.userId(), "purchase.invoice.posted", invoiceId);
        return getInvoice(user.businessId(), invoiceId, "purchase");
    }

    public List<Invoice> listInvoices(UUID businessId, String type) {
        boolean sale = requireType(type) == InvoiceType.SALE;
        String table = sale ? "sales_invoices" : "purchase_invoices";
        String partyColumn = sale ? "customer_id" : "supplier_id";
        String dateColumn = sale ? "invoice_date" : "purchase_date";
        String numberColumn = sale ? "i.invoice_number" : "i.supplier_reference";
        String financialYearColumn = sale ? "i.financial_year" : "''::varchar";
        return jdbcClient.sql("""
                        SELECT i.id, %s AS invoice_number, i.status, i.%s AS document_date,
                               %s AS financial_year, i.due_date, i.grand_total, i.amount_paid, i.currency_code,
                               i.business_id, i.branch_id, i.%s AS party_id
                        FROM %s i
                        WHERE i.business_id = :businessId AND i.archived_at IS NULL
                        ORDER BY i.created_at DESC
                        LIMIT 200
                        """.formatted(numberColumn, dateColumn, financialYearColumn, partyColumn, table))
                .param("businessId", businessId)
                .query((rs, row) -> new Invoice(
                        rs.getObject("id", UUID.class),
                        rs.getObject("branch_id", UUID.class),
                        rs.getString("financial_year"),
                        rs.getString("invoice_number"),
                        rs.getString("status"),
                        rs.getObject("document_date", LocalDate.class),
                        rs.getObject("due_date", LocalDate.class),
                        rs.getObject("party_id", UUID.class),
                        rs.getString("currency_code"),
                        rs.getBigDecimal("grand_total"),
                        rs.getBigDecimal("amount_paid"),
                        null,
                        List.of()))
                .list();
    }

    public Invoice getInvoice(UUID businessId, UUID invoiceId, String type) {
        InvoiceType invoiceType = requireType(type);
        String table = invoiceType == InvoiceType.SALE ? "sales_invoices" : "purchase_invoices";
        String partyColumn = invoiceType == InvoiceType.SALE ? "customer_id" : "supplier_id";
        String dateColumn = invoiceType == InvoiceType.SALE ? "invoice_date" : "purchase_date";
        String numberColumn = invoiceType == InvoiceType.SALE ? "i.invoice_number" : "i.supplier_reference";
        String financialYearColumn = invoiceType == InvoiceType.SALE ? "i.financial_year" : "''::varchar";
        InvoiceHeader header = jdbcClient.sql("""
                        SELECT i.id, i.branch_id, %s AS financial_year, %s AS invoice_number,
                               i.status, i.%s AS document_date, i.due_date, i.%s AS party_id,
                               i.currency_code, i.grand_total, i.amount_paid, i.notes
                        FROM %s i
                        WHERE i.id = :id AND i.business_id = :businessId AND i.archived_at IS NULL
                        """.formatted(financialYearColumn, numberColumn, dateColumn, partyColumn, table))
                .param("id", invoiceId)
                .param("businessId", businessId)
                .query((rs, row) -> new InvoiceHeader(
                        rs.getObject("id", UUID.class),
                        rs.getObject("branch_id", UUID.class),
                        rs.getString("financial_year"),
                        rs.getString("invoice_number"),
                        rs.getString("status"),
                        rs.getObject("document_date", LocalDate.class),
                        rs.getObject("due_date", LocalDate.class),
                        rs.getObject("party_id", UUID.class),
                        rs.getString("currency_code"),
                        rs.getBigDecimal("grand_total"),
                        rs.getBigDecimal("amount_paid"),
                        rs.getString("notes")))
                .optional()
                .orElseThrow(() -> new InvoiceNotFoundException());
        return new Invoice(
                header.id(),
                header.branchId(),
                header.financialYear(),
                header.invoiceNumber(),
                header.status(),
                header.documentDate(),
                header.dueDate(),
                header.partyId(),
                header.currencyCode(),
                header.grandTotal(),
                header.amountPaid(),
                header.notes(),
                invoiceLines(businessId, invoiceId, type));
    }

    public byte[] renderPdf(Invoice invoice) {
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            int linesPerPage = 40;
            int pageCount = Math.max(1, (invoice.lines().size() + linesPerPage - 1) / linesPerPage);
            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                    float y = 750;
                    String pageTitle = pageIndex == 0 ? "DukaanAI - Invoice" : "DukaanAI - Invoice (continued)";
                    y = drawText(stream, bold, 18, 50, y, pageTitle);
                    y = drawText(stream, font, 10, 50, y - 10,
                            "Invoice number: " + valueOr(invoice.invoiceNumber(), "DRAFT"));
                    y = drawText(stream, font, 10, 50, y - 4, "Date: " + invoice.documentDate());
                    y = drawText(stream, font, 10, 50, y - 4, "Customer/Supplier ID: " + invoice.partyId());
                    y = drawText(stream, bold, 10, 50, y - 20,
                            "Description                 Qty       Unit price       Tax       Total");

                    int start = pageIndex * linesPerPage;
                    int end = Math.min(start + linesPerPage, invoice.lines().size());
                    for (InvoiceLine line : invoice.lines().subList(start, end)) {
                        String description = line.description().length() > 25
                                ? line.description().substring(0, 25)
                                : line.description();
                        y = drawText(stream, font, 9, 50, y - 12, String.format(
                                Locale.ROOT,
                                "%-26s %8s %14s %10s %12s",
                                description,
                                line.quantity().stripTrailingZeros().toPlainString(),
                                line.unitPrice().toPlainString(),
                                line.taxAmount().toPlainString(),
                                line.lineTotal().toPlainString()));
                    }
                    if (pageIndex == pageCount - 1) {
                        y = drawText(stream, bold, 11, 50, y - 20,
                                "Total " + invoice.currencyCode() + " " + invoice.grandTotal().toPlainString());
                        drawText(stream, font, 9, 50, y - 15,
                                "Generated by DukaanAI. Confirm applicable tax requirements independently.");
                    }
                }
            }
            document.save(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new InvoiceDocumentException("Unable to generate invoice PDF.", exception);
        }
    }

    private float drawText(
            PDPageContentStream stream,
            PDType1Font font,
            int size,
            float x,
            float y,
            String text) throws IOException {
        stream.beginText();
        stream.setFont(font, size);
        stream.newLineAtOffset(x, y);
        stream.showText(safePdfText(text));
        stream.endText();
        return y;
    }

    private String safePdfText(String text) {
        return text == null ? "" : text.replaceAll("[^\\x20-\\x7E]", "?");
    }

    private Invoice lockInvoice(UUID businessId, UUID invoiceId, String type) {
        InvoiceType invoiceType = requireType(type);
        String table = invoiceType == InvoiceType.SALE ? "sales_invoices" : "purchase_invoices";
        return jdbcClient.sql("SELECT id FROM " + table
                        + " WHERE id = :id AND business_id = :businessId FOR UPDATE")
                .param("id", invoiceId)
                .param("businessId", businessId)
                .query(UUID.class)
                .optional()
                .map(id -> getInvoice(businessId, id, type))
                .orElseThrow(InvoiceNotFoundException::new);
    }

    private List<InvoiceLine> invoiceLines(UUID businessId, UUID invoiceId, String type) {
        boolean sale = requireType(type) == InvoiceType.SALE;
        String table = sale ? "sales_invoice_lines" : "purchase_invoice_lines";
        String fk = sale ? "invoice_id" : "purchase_invoice_id";
        String unitPrice = sale ? "unit_price" : "unit_cost";
        return jdbcClient.sql("SELECT id, product_id, description, quantity, " + unitPrice
                        + " AS unit_price, discount_amount, tax_rate, taxable_amount, tax_amount, line_total "
                        + "FROM " + table + " WHERE business_id = :businessId AND " + fk
                        + " = :invoiceId ORDER BY created_at, id")
                .param("businessId", businessId)
                .param("invoiceId", invoiceId)
                .query((rs, row) -> new InvoiceLine(
                        rs.getObject("id", UUID.class),
                        rs.getObject("product_id", UUID.class),
                        rs.getString("description"),
                        rs.getBigDecimal("quantity"),
                        rs.getBigDecimal("unit_price"),
                        rs.getBigDecimal("discount_amount"),
                        rs.getBigDecimal("tax_rate"),
                        rs.getBigDecimal("taxable_amount"),
                        rs.getBigDecimal("tax_amount"),
                        rs.getBigDecimal("line_total")))
                .list();
    }

    private CalculatedLine calculateLine(
            Product product,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal taxRate,
            BigDecimal discount) {
        BigDecimal normalizedQuantity = quantity.setScale(6, ROUNDING);
        BigDecimal gross = money(unitPrice.multiply(normalizedQuantity));
        if (discount.compareTo(gross) > 0) {
            throw new InvalidInvoiceRequestException("Line discount cannot exceed the line amount.");
        }
        BigDecimal taxable = money(gross.subtract(discount));
        BigDecimal tax = money(taxable.multiply(taxRate).divide(BigDecimal.valueOf(100), MONEY_SCALE + 4, ROUNDING));
        return new CalculatedLine(product, normalizedQuantity, money(unitPrice), discount, money(taxRate),
                taxable, tax, money(taxable.add(tax)));
    }

    private Totals totals(List<CalculatedLine> lines) {
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        for (CalculatedLine line : lines) {
            subtotal = subtotal.add(line.unitPrice().multiply(line.quantity()));
            discount = discount.add(line.discount());
            taxable = taxable.add(line.taxable());
            tax = tax.add(line.tax());
        }
        subtotal = money(subtotal);
        discount = money(discount);
        taxable = money(taxable);
        tax = money(tax);
        return new Totals(subtotal, discount, taxable, tax, money(taxable.add(tax)));
    }

    private Product product(UUID businessId, UUID productId) {
        return jdbcClient.sql("""
                        SELECT id, sku, name, product_type, sale_price, purchase_price, tax_rate
                        FROM products
                        WHERE id = :productId AND business_id = :businessId
                          AND archived_at IS NULL AND is_active
                        """)
                .param("productId", productId)
                .param("businessId", businessId)
                .query((rs, row) -> new Product(
                        rs.getObject("id", UUID.class),
                        rs.getString("sku"),
                        rs.getString("name"),
                        rs.getString("product_type"),
                        rs.getBigDecimal("sale_price"),
                        rs.getBigDecimal("purchase_price"),
                        rs.getBigDecimal("tax_rate")))
                .optional()
                .orElseThrow(() -> new InvoiceNotFoundException("Product is unavailable in this business."));
    }

    private void requireParty(UUID businessId, UUID partyId, String type) {
        Integer found = jdbcClient.sql("""
                        SELECT 1 FROM parties
                        WHERE id = :partyId AND business_id = :businessId
                          AND archived_at IS NULL
                          AND (party_type = :type OR party_type = 'both')
                        """)
                .param("partyId", partyId)
                .param("businessId", businessId)
                .param("type", type)
                .query(Integer.class)
                .optional()
                .orElse(null);
        if (found == null) {
            throw new InvoiceNotFoundException("Customer or supplier is unavailable in this business.");
        }
    }

    private UUID defaultBranch(UUID businessId) {
        return jdbcClient.sql("""
                        SELECT id FROM branches
                        WHERE business_id = :businessId AND is_default AND archived_at IS NULL
                        """)
                .param("businessId", businessId)
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new InvoiceNotFoundException("Business has no active default branch."));
    }

    private BusinessSettings businessSettings(UUID businessId, LocalDate documentDate) {
        BusinessSettings settings = jdbcClient.sql("""
                        SELECT currency_code, financial_year_start_month, financial_year_start_day,
                               invoice_number_prefix
                        FROM businesses WHERE id = :businessId AND archived_at IS NULL
                        """)
                .param("businessId", businessId)
                .query((rs, row) -> new BusinessSettings(
                        rs.getString("currency_code"),
                        rs.getInt("financial_year_start_month"),
                        rs.getInt("financial_year_start_day"),
                        rs.getString("invoice_number_prefix"),
                        null))
                .optional()
                .orElseThrow(() -> new InvoiceNotFoundException("Business was not found."));
        int year = documentDate.getMonthValue() < settings.financialYearStartMonth()
                || (documentDate.getMonthValue() == settings.financialYearStartMonth()
                        && documentDate.getDayOfMonth() < settings.financialYearStartDay())
                ? documentDate.getYear() - 1
                : documentDate.getYear();
        String financialYear = year + "-" + (year + 1);
        return new BusinessSettings(
                settings.currencyCode(),
                settings.financialYearStartMonth(),
                settings.financialYearStartDay(),
                settings.invoicePrefix(),
                financialYear);
    }

    private String assignInvoiceNumber(UUID businessId, Invoice invoice) {
        jdbcClient.sql("SELECT id FROM businesses WHERE id = :businessId FOR UPDATE")
                .param("businessId", businessId)
                .query(UUID.class)
                .single();
        String prefix = jdbcClient.sql("SELECT COALESCE(invoice_number_prefix, 'INV') FROM businesses WHERE id = :businessId")
                .param("businessId", businessId)
                .query(String.class)
                .single();
        BusinessSettings settings = businessSettings(businessId, invoice.documentDate());
        int financialYearStart = Integer.parseInt(invoice.financialYear().substring(0, 4));
        LocalDate startDate = LocalDate.of(
                financialYearStart,
                settings.financialYearStartMonth(),
                settings.financialYearStartDay());
        LocalDate endDate = startDate.plusYears(1);
        long sequence = jdbcClient.sql("""
                        SELECT count(*) + 1
                        FROM sales_invoices
                        WHERE business_id = :businessId AND invoice_date >= :startDate
                          AND invoice_date < :endDate AND invoice_number IS NOT NULL
                        """)
                .param("businessId", businessId)
                .param("startDate", startDate)
                .param("endDate", endDate)
                .query(Long.class)
                .single();
        return prefix + "-" + invoice.financialYear() + "-" + String.format(Locale.ROOT, "%06d", sequence);
    }

    private void changeStock(
            AuthenticatedBusinessUser user,
            Invoice invoice,
            InvoiceLine line,
            int direction,
            String movementType) {
        UUID warehouseId = jdbcClient.sql("""
                        SELECT id FROM warehouses
                        WHERE business_id = :businessId AND branch_id = :branchId AND is_default
                          AND archived_at IS NULL
                        """)
                .param("businessId", user.businessId())
                .param("branchId", invoice.branchId())
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new InvoiceNotFoundException("Branch has no default warehouse."));
        jdbcClient.sql("""
                        INSERT INTO stock_balances (business_id, warehouse_id, product_id, quantity)
                        VALUES (:businessId, :warehouseId, :productId, 0)
                        ON CONFLICT (business_id, warehouse_id, product_id) DO NOTHING
                        """)
                .param("businessId", user.businessId())
                .param("warehouseId", warehouseId)
                .param("productId", line.productId())
                .update();
        BigDecimal current = jdbcClient.sql("""
                        SELECT quantity FROM stock_balances
                        WHERE business_id = :businessId AND warehouse_id = :warehouseId AND product_id = :productId
                        FOR UPDATE
                        """)
                .param("businessId", user.businessId())
                .param("warehouseId", warehouseId)
                .param("productId", line.productId())
                .query(BigDecimal.class)
                .single();
        BigDecimal delta = line.quantity().multiply(BigDecimal.valueOf(direction));
        if (current.add(delta).signum() < 0) {
            throw new InvalidInvoiceRequestException(
                    "Insufficient stock for product " + line.productId() + "; sale was not posted.");
        }
        jdbcClient.sql("""
                        UPDATE stock_balances SET quantity = quantity + :delta, updated_at = now()
                        WHERE business_id = :businessId AND warehouse_id = :warehouseId AND product_id = :productId
                        """)
                .param("delta", delta)
                .param("businessId", user.businessId())
                .param("warehouseId", warehouseId)
                .param("productId", line.productId())
                .update();
        jdbcClient.sql("""
                        INSERT INTO stock_movements (
                            business_id, warehouse_id, product_id, movement_type, quantity_delta,
                            unit_cost, source_type, source_id, created_by
                        ) VALUES (
                            :businessId, :warehouseId, :productId, :movementType, :delta,
                            :unitCost, :sourceType, :sourceId, :createdBy
                        )
                        """)
                .param("businessId", user.businessId())
                .param("warehouseId", warehouseId)
                .param("productId", line.productId())
                .param("movementType", movementType)
                .param("delta", delta)
                .param("unitCost", line.unitPrice())
                .param("sourceType", movementType.equals("sale") ? "sales_invoice" : "purchase_invoice")
                .param("sourceId", invoice.id())
                .param("createdBy", user.userId())
                .update();
    }

    private void createSalesJournal(AuthenticatedBusinessUser user, Invoice invoice, String invoiceNumber) {
        UUID journalId = insertJournal(
                user,
                invoice.documentDate(),
                "sales_invoice",
                invoice.id(),
                "Sales invoice " + invoiceNumber);
        UUID ar = account(user.businessId(), "ACCOUNTS_RECEIVABLE");
        UUID sales = account(user.businessId(), "SALES");
        UUID tax = account(user.businessId(), "OUTPUT_TAX");
        addJournalLine(user.businessId(), journalId, ar, invoice.partyId(), invoice.grandTotal(), BigDecimal.ZERO);
        BigDecimal taxTotal = invoice.lines().stream()
                .map(InvoiceLine::taxAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal taxable = invoice.grandTotal().subtract(taxTotal);
        if (taxable.signum() > 0) {
            addJournalLine(user.businessId(), journalId, sales, null, BigDecimal.ZERO, taxable);
        }
        if (taxTotal.signum() > 0) {
            addJournalLine(user.businessId(), journalId, tax, null, BigDecimal.ZERO, taxTotal);
        }
    }

    private void createPurchaseJournal(AuthenticatedBusinessUser user, Invoice invoice) {
        UUID journalId = insertJournal(
                user,
                invoice.documentDate(),
                "purchase_invoice",
                invoice.id(),
                "Purchase invoice");
        UUID inventory = account(user.businessId(), "INVENTORY");
        UUID inputTax = account(user.businessId(), "INPUT_TAX");
        UUID ap = account(user.businessId(), "ACCOUNTS_PAYABLE");
        BigDecimal taxTotal = invoice.lines().stream()
                .map(InvoiceLine::taxAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal taxable = invoice.grandTotal().subtract(taxTotal);
        if (taxable.signum() > 0) {
            addJournalLine(user.businessId(), journalId, inventory, null, taxable, BigDecimal.ZERO);
        }
        if (taxTotal.signum() > 0) {
            addJournalLine(user.businessId(), journalId, inputTax, null, taxTotal, BigDecimal.ZERO);
        }
        addJournalLine(user.businessId(), journalId, ap, invoice.partyId(), BigDecimal.ZERO, invoice.grandTotal());
    }

    private UUID insertJournal(
            AuthenticatedBusinessUser user,
            LocalDate date,
            String sourceType,
            UUID sourceId,
            String description) {
        return jdbcClient.sql("""
                        INSERT INTO journal_entries (
                            business_id, entry_date, source_type, source_id, status,
                            description, created_by, posted_at
                        ) VALUES (
                            :businessId, :entryDate, :sourceType, :sourceId, 'posted',
                            :description, :createdBy, now()
                        )
                        RETURNING id
                        """)
                .param("businessId", user.businessId())
                .param("entryDate", date)
                .param("sourceType", sourceType)
                .param("sourceId", sourceId)
                .param("description", description)
                .param("createdBy", user.userId())
                .query(UUID.class)
                .single();
    }

    private UUID account(UUID businessId, String code) {
        return jdbcClient.sql("SELECT id FROM accounts WHERE business_id = :businessId AND code = :code")
                .param("businessId", businessId)
                .param("code", code)
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new InvalidInvoiceRequestException("Required account mapping is missing: " + code));
    }

    private void addJournalLine(
            UUID businessId,
            UUID journalId,
            UUID accountId,
            UUID partyId,
            BigDecimal debit,
            BigDecimal credit) {
        jdbcClient.sql("""
                        INSERT INTO journal_lines (
                            business_id, journal_entry_id, account_id, party_id, debit, credit
                        ) VALUES (
                            :businessId, :journalId, :accountId, :partyId, :debit, :credit
                        )
                        """)
                .param("businessId", businessId)
                .param("journalId", journalId)
                .param("accountId", accountId)
                .param("partyId", partyId)
                .param("debit", money(debit))
                .param("credit", money(credit))
                .update();
    }

    private void insertAudit(UUID businessId, UUID userId, String action, UUID entityId) {
        jdbcClient.sql("""
                        INSERT INTO audit_logs (business_id, actor_user_id, action, entity_type, entity_id, result)
                        VALUES (:businessId, :userId, :action, 'invoice', :entityId, 'success')
                        """)
                .param("businessId", businessId)
                .param("userId", userId)
                .param("action", action)
                .param("entityId", entityId)
                .update();
    }

    private InvoiceType requireType(String type) {
        if ("sale".equals(type)) {
            return InvoiceType.SALE;
        }
        if ("purchase".equals(type)) {
            return InvoiceType.PURCHASE;
        }
        throw new IllegalArgumentException("Invoice type must be sale or purchase.");
    }

    private BigDecimal money(BigDecimal value) {
        return value.setScale(MONEY_SCALE, ROUNDING);
    }

    private String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String valueOr(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private enum InvoiceType {
        SALE,
        PURCHASE
    }

    private record Product(
            UUID id,
            String sku,
            String name,
            String productType,
            BigDecimal salePrice,
            BigDecimal purchasePrice,
            BigDecimal taxRate) {
    }

    private record CalculatedLine(
            Product product,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal discount,
            BigDecimal taxRate,
            BigDecimal taxable,
            BigDecimal tax,
            BigDecimal total) {
    }

    private record Totals(
            BigDecimal subtotal,
            BigDecimal discount,
            BigDecimal taxable,
            BigDecimal tax,
            BigDecimal grand) {
    }

    private record BusinessSettings(
            String currencyCode,
            int financialYearStartMonth,
            int financialYearStartDay,
            String invoicePrefix,
            String financialYear) {
    }

    private record InvoiceHeader(
            UUID id,
            UUID branchId,
            String financialYear,
            String invoiceNumber,
            String status,
            LocalDate documentDate,
            LocalDate dueDate,
            UUID partyId,
            String currencyCode,
            BigDecimal grandTotal,
            BigDecimal amountPaid,
            String notes) {
    }

    public record Invoice(
            UUID id,
            UUID branchId,
            String financialYear,
            String invoiceNumber,
            String status,
            LocalDate documentDate,
            LocalDate dueDate,
            UUID partyId,
            String currencyCode,
            BigDecimal grandTotal,
            BigDecimal amountPaid,
            String notes,
            List<InvoiceLine> lines) {
    }

    public record InvoiceLine(
            UUID id,
            UUID productId,
            String description,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal discountAmount,
            BigDecimal taxRate,
            BigDecimal taxableAmount,
            BigDecimal taxAmount,
            BigDecimal lineTotal) {
    }
}
