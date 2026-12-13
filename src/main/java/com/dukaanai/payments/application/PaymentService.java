package com.dukaanai.payments.application;

import com.dukaanai.payments.api.PaymentController.AllocationRequest;
import com.dukaanai.payments.api.PaymentController.PaymentRequest;
import com.dukaanai.security.AuthenticatedBusinessUser;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {

    private final JdbcClient jdbcClient;

    public PaymentService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional
    public Payment record(
            AuthenticatedBusinessUser user,
            String idempotencyKey,
            String type,
            PaymentRequest request) {
        String operation = "record_" + type;
        String requestHash = requestHash(type, request);
        int inserted = jdbcClient.sql("""
                        INSERT INTO idempotency_keys (business_id, operation, idempotency_key, request_hash)
                        VALUES (:businessId, :operation, :key, :requestHash)
                        ON CONFLICT (business_id, operation, idempotency_key) DO NOTHING
                        """)
                .param("businessId", user.businessId())
                .param("operation", operation)
                .param("key", idempotencyKey)
                .param("requestHash", requestHash)
                .update();
        if (inserted == 0) {
            IdempotentResponse previous = jdbcClient.sql("""
                            SELECT request_hash, response_body ->> 'paymentId' AS payment_id
                            FROM idempotency_keys
                            WHERE business_id = :businessId AND operation = :operation
                              AND idempotency_key = :key
                            FOR UPDATE
                            """)
                    .param("businessId", user.businessId())
                    .param("operation", operation)
                    .param("key", idempotencyKey)
                    .query((rs, row) -> new IdempotentResponse(
                            rs.getString("request_hash"), rs.getString("payment_id")))
                    .single();
            if (!requestHash.equals(previous.requestHash()) || previous.paymentId() == null) {
                throw new IdempotencyConflictException(
                        "Idempotency-Key was already used with a different or incomplete request.");
            }
            return get(user.businessId(), UUID.fromString(previous.paymentId()));
        }

        BigDecimal allocated = request.allocations().stream()
                .map(AllocationRequest::amount)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (allocated.compareTo(request.amount()) > 0) {
            throw new InvalidPaymentRequestException("Allocated amounts cannot exceed the payment amount.");
        }
        String requiredPartyType = type.equals("receipt") ? "customer" : "supplier";
        boolean partyExists = jdbcClient.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM parties
                            WHERE id = :partyId AND business_id = :businessId
                              AND archived_at IS NULL AND party_type IN (:requiredType, 'both')
                        )
                        """)
                .param("partyId", request.partyId())
                .param("businessId", user.businessId())
                .param("requiredType", requiredPartyType)
                .query(Boolean.class)
                .single();
        if (!partyExists) {
            throw new PaymentResourceNotFoundException("Customer or supplier was not found.");
        }

        List<InvoiceAllocation> allocations = new ArrayList<>();
        for (AllocationRequest allocation : request.allocations()) {
            allocations.add(lockAndAllocate(
                    user.businessId(), request.partyId(), type, allocation));
        }
        UUID paymentId = jdbcClient.sql("""
                        INSERT INTO payments (
                            business_id, party_id, payment_type, payment_date, amount, method,
                            reference, notes, created_by
                        ) VALUES (
                            :businessId, :partyId, :type, :paymentDate, :amount, :method,
                            :reference, :notes, :createdBy
                        )
                        RETURNING id
                        """)
                .param("businessId", user.businessId())
                .param("partyId", request.partyId())
                .param("type", type)
                .param("paymentDate", request.paymentDate())
                .param("amount", request.amount())
                .param("method", request.method())
                .param("reference", request.reference())
                .param("notes", request.notes())
                .param("createdBy", user.userId())
                .query(UUID.class)
                .single();
        for (InvoiceAllocation allocation : allocations) {
            jdbcClient.sql("""
                            INSERT INTO payment_allocations (
                                business_id, payment_id, sales_invoice_id, purchase_invoice_id, allocated_amount
                            ) VALUES (
                                :businessId, :paymentId, :salesInvoiceId, :purchaseInvoiceId, :amount
                            )
                            """)
                    .param("businessId", user.businessId())
                    .param("paymentId", paymentId)
                    .param("salesInvoiceId", type.equals("receipt") ? allocation.invoiceId() : null)
                    .param("purchaseInvoiceId", type.equals("payment") ? allocation.invoiceId() : null)
                    .param("amount", allocation.amount())
                    .update();
        }
        createJournal(user, paymentId, type, request, allocated);

        jdbcClient.sql("""
                        UPDATE idempotency_keys
                        SET response_status = 201, response_body = jsonb_build_object('paymentId', :paymentId)
                        WHERE business_id = :businessId AND operation = :operation AND idempotency_key = :key
                        """)
                .param("paymentId", paymentId.toString())
                .param("businessId", user.businessId())
                .param("operation", operation)
                .param("key", idempotencyKey)
                .update();
        return get(user.businessId(), paymentId);
    }

    private InvoiceAllocation lockAndAllocate(
            UUID businessId,
            UUID partyId,
            String type,
            AllocationRequest allocation) {
        String table = type.equals("receipt") ? "sales_invoices" : "purchase_invoices";
        String partyColumn = type.equals("receipt") ? "customer_id" : "supplier_id";
        InvoiceDue due = jdbcClient.sql("""
                        SELECT grand_total - amount_paid AS due, status
                        FROM %s
                        WHERE id = :invoiceId AND business_id = :businessId AND %s = :partyId
                        FOR UPDATE
                        """.formatted(table, partyColumn))
                .param("invoiceId", allocation.invoiceId())
                .param("businessId", businessId)
                .param("partyId", partyId)
                .query((rs, row) -> new InvoiceDue(rs.getBigDecimal("due"), rs.getString("status")))
                .optional()
                .orElseThrow(() -> new PaymentResourceNotFoundException("Invoice was not found."));
        if (!List.of("posted", "partially_paid").contains(due.status())) {
            throw new InvalidPaymentRequestException("Payments can only be allocated to posted invoices.");
        }
        if (allocation.amount().compareTo(due.due()) > 0) {
            throw new InvalidPaymentRequestException("Allocation exceeds the invoice's outstanding balance.");
        }
        jdbcClient.sql("""
                        UPDATE %s
                        SET amount_paid = amount_paid + :amount,
                            status = CASE WHEN amount_paid + :amount >= grand_total
                                          THEN 'paid' ELSE 'partially_paid' END,
                            updated_at = now()
                        WHERE id = :invoiceId AND business_id = :businessId
                        """.formatted(table))
                .param("amount", allocation.amount())
                .param("invoiceId", allocation.invoiceId())
                .param("businessId", businessId)
                .update();
        return new InvoiceAllocation(allocation.invoiceId(), allocation.amount());
    }

    private void createJournal(
            AuthenticatedBusinessUser user,
            UUID paymentId,
            String type,
            PaymentRequest request,
            BigDecimal allocated) {
        UUID journalId = jdbcClient.sql("""
                        INSERT INTO journal_entries (
                            business_id, entry_date, source_type, source_id, description,
                            created_by, posted_at
                        ) VALUES (
                            :businessId, :entryDate, 'payment', :sourceId, :description,
                            :createdBy, now()
                        )
                        RETURNING id
                        """)
                .param("businessId", user.businessId())
                .param("entryDate", request.paymentDate())
                .param("sourceId", paymentId)
                .param("description", (type.equals("receipt") ? "Receipt " : "Payment ") + paymentId)
                .param("createdBy", user.userId())
                .query(UUID.class)
                .single();
        BigDecimal unallocated = request.amount().subtract(allocated);
        if (type.equals("receipt")) {
            addJournalLine(
                    user.businessId(), journalId, fundsAccount(request.method()), request.partyId(),
                    request.amount(), BigDecimal.ZERO);
            addJournalLine(user.businessId(), journalId, "ACCOUNTS_RECEIVABLE", request.partyId(), BigDecimal.ZERO, allocated);
            addJournalLine(user.businessId(), journalId, "CUSTOMER_ADVANCES", request.partyId(), BigDecimal.ZERO, unallocated);
        } else {
            addJournalLine(user.businessId(), journalId, "ACCOUNTS_PAYABLE", request.partyId(), allocated, BigDecimal.ZERO);
            addJournalLine(user.businessId(), journalId, "SUPPLIER_ADVANCES", request.partyId(), unallocated, BigDecimal.ZERO);
            addJournalLine(
                    user.businessId(), journalId, fundsAccount(request.method()), request.partyId(),
                    BigDecimal.ZERO, request.amount());
        }
        int inserted = jdbcClient.sql("""
                        INSERT INTO audit_logs (
                            business_id, actor_user_id, action, entity_type, entity_id, result
                        ) VALUES (:businessId, :userId, :action, 'payment', :paymentId, 'success')
                        """)
                .param("businessId", user.businessId())
                .param("userId", user.userId())
                .param("action", type.equals("receipt") ? "payment.received" : "payment.sent")
                .param("paymentId", paymentId)
                .update();
    }

    private void addJournalLine(
            UUID businessId, UUID journalId, String accountCode, UUID partyId, BigDecimal debit, BigDecimal credit) {
        if (debit.signum() == 0 && credit.signum() == 0) {
            return;
        }
        int inserted = jdbcClient.sql("""
                        INSERT INTO journal_lines (
                            business_id, journal_entry_id, account_id, party_id, debit, credit
                        )
                        SELECT :businessId, :journalId, id, :partyId, :debit, :credit
                        FROM accounts WHERE business_id = :businessId AND code = :accountCode AND is_active
                        """)
                .param("businessId", businessId)
                .param("journalId", journalId)
                .param("partyId", partyId)
                .param("debit", debit)
                .param("credit", credit)
                .param("accountCode", accountCode)
                .update();
        if (inserted != 1) {
            throw new InvalidPaymentRequestException("Required account mapping is missing: " + accountCode);
        }
    }

    private String fundsAccount(String method) {
        return "bank".equals(method) || "upi_manual".equals(method) || "credit".equals(method)
                ? "BANK"
                : "CASH";
    }

    @Transactional(readOnly = true)
    public List<Payment> list(UUID businessId, LocalDate fromDate, LocalDate toDate) {
        LocalDate from = fromDate == null ? LocalDate.of(1900, 1, 1) : fromDate;
        LocalDate to = toDate == null ? LocalDate.of(2999, 12, 31) : toDate;
        if (from.isAfter(to)) {
            throw new InvalidPaymentRequestException("fromDate cannot be after toDate.");
        }
        return jdbcClient.sql("""
                        SELECT p.id, p.party_id, pa.name AS party_name, p.payment_type, p.payment_date,
                               p.amount, p.currency_code, p.method, p.reference, p.status, p.notes,
                               COALESCE(SUM(al.allocated_amount), 0) AS allocated_amount
                        FROM payments p
                        JOIN parties pa ON pa.id = p.party_id AND pa.business_id = p.business_id
                        LEFT JOIN payment_allocations al ON al.payment_id = p.id AND al.business_id = p.business_id
                        WHERE p.business_id = :businessId AND p.payment_date BETWEEN :fromDate AND :toDate
                        GROUP BY p.id, pa.name
                        ORDER BY p.payment_date DESC, p.created_at DESC
                        LIMIT 500
                        """)
                .param("businessId", businessId)
                .param("fromDate", from)
                .param("toDate", to)
                .query((rs, row) -> paymentSummary(rs))
                .list()
                .stream()
                .map(this::withAllocations)
                .toList();
    }

    @Transactional(readOnly = true)
    public Payment get(UUID businessId, UUID paymentId) {
        return jdbcClient.sql("""
                        SELECT p.id, p.party_id, pa.name AS party_name, p.payment_type, p.payment_date,
                               p.amount, p.currency_code, p.method, p.reference, p.status, p.notes,
                               COALESCE(SUM(al.allocated_amount), 0) AS allocated_amount
                        FROM payments p
                        JOIN parties pa ON pa.id = p.party_id AND pa.business_id = p.business_id
                        LEFT JOIN payment_allocations al ON al.payment_id = p.id AND al.business_id = p.business_id
                        WHERE p.business_id = :businessId AND p.id = :paymentId
                        GROUP BY p.id, pa.name
                        """)
                .param("businessId", businessId)
                .param("paymentId", paymentId)
                .query((rs, row) -> paymentSummary(rs))
                .optional()
                .map(this::withAllocations)
                .orElseThrow(() -> new PaymentResourceNotFoundException("Payment was not found."));
    }

    private PaymentSummary paymentSummary(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new PaymentSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("party_id", UUID.class),
                rs.getString("party_name"),
                rs.getString("payment_type"),
                rs.getObject("payment_date", LocalDate.class),
                rs.getBigDecimal("amount"),
                rs.getString("currency_code").trim(),
                rs.getString("method"),
                rs.getString("reference"),
                rs.getString("status"),
                rs.getString("notes"),
                rs.getBigDecimal("allocated_amount"));
    }

    private Payment withAllocations(PaymentSummary summary) {
        List<PaymentAllocation> allocations = jdbcClient.sql("""
                        SELECT COALESCE(sales_invoice_id, purchase_invoice_id) AS invoice_id, allocated_amount
                        FROM payment_allocations
                        WHERE payment_id = :paymentId
                        ORDER BY created_at, id
                        """)
                .param("paymentId", summary.id())
                .query((allocationRs, row) -> new PaymentAllocation(
                        allocationRs.getObject("invoice_id", UUID.class),
                        allocationRs.getBigDecimal("allocated_amount")))
                .list();
        return new Payment(
                summary.id(),
                summary.partyId(),
                summary.partyName(),
                summary.type(),
                summary.paymentDate(),
                summary.amount(),
                summary.currencyCode(),
                summary.method(),
                summary.reference(),
                summary.status(),
                summary.notes(),
                summary.allocatedAmount(),
                allocations);
    }

    private String requestHash(String type, PaymentRequest request) {
        String value = type + "|" + request.partyId() + "|" + request.paymentDate()
                + "|" + request.amount().stripTrailingZeros().toPlainString() + "|" + request.method()
                + "|" + request.reference() + "|" + request.notes() + "|"
                + request.allocations().stream()
                        .map(a -> a.invoiceId() + ":" + a.amount().stripTrailingZeros().toPlainString())
                        .reduce((a, b) -> a + "," + b)
                        .orElse("");
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    public record Payment(
            UUID id,
            UUID partyId,
            String partyName,
            String type,
            LocalDate paymentDate,
            BigDecimal amount,
            String currencyCode,
            String method,
            String reference,
            String status,
            String notes,
            BigDecimal allocatedAmount,
            List<PaymentAllocation> allocations) {
    }

    public record PaymentAllocation(UUID invoiceId, BigDecimal amount) {
    }

    private record InvoiceDue(BigDecimal due, String status) {
    }

    private record InvoiceAllocation(UUID invoiceId, BigDecimal amount) {
    }

    private record IdempotentResponse(String requestHash, String paymentId) {
    }

    private record PaymentSummary(
            UUID id,
            UUID partyId,
            String partyName,
            String type,
            LocalDate paymentDate,
            BigDecimal amount,
            String currencyCode,
            String method,
            String reference,
            String status,
            String notes,
            BigDecimal allocatedAmount) {
    }
}
