package com.dukaanai.expenses.application;

import com.dukaanai.expenses.api.ExpenseController.ExpenseRequest;
import com.dukaanai.payments.application.IdempotencyConflictException;
import com.dukaanai.security.AuthenticatedBusinessUser;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExpenseService {

    private final JdbcClient jdbcClient;

    public ExpenseService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional
    public Expense create(AuthenticatedBusinessUser user, String idempotencyKey, ExpenseRequest request) {
        String requestHash = requestHash(request);
        int inserted = jdbcClient.sql("""
                        INSERT INTO idempotency_keys (business_id, operation, idempotency_key, request_hash)
                        VALUES (:businessId, 'record_expense', :key, :requestHash)
                        ON CONFLICT (business_id, operation, idempotency_key) DO NOTHING
                        """)
                .param("businessId", user.businessId())
                .param("key", idempotencyKey)
                .param("requestHash", requestHash)
                .update();
        if (inserted == 0) {
            IdempotentExpense previous = jdbcClient.sql("""
                            SELECT request_hash, response_body ->> 'expenseId' AS expense_id
                            FROM idempotency_keys
                            WHERE business_id = :businessId
                              AND operation = 'record_expense'
                              AND idempotency_key = :key
                            FOR UPDATE
                            """)
                    .param("businessId", user.businessId())
                    .param("key", idempotencyKey)
                    .query((rs, row) -> new IdempotentExpense(
                            rs.getString("request_hash"), rs.getString("expense_id")))
                    .single();
            if (!requestHash.equals(previous.requestHash()) || previous.expenseId() == null) {
                throw new IdempotencyConflictException(
                        "Idempotency-Key was already used with a different or incomplete request.");
            }
            return get(user.businessId(), UUID.fromString(previous.expenseId()));
        }

        UUID branchId = jdbcClient.sql("""
                        SELECT id FROM branches
                        WHERE business_id = :businessId AND is_default AND archived_at IS NULL
                        """)
                .param("businessId", user.businessId())
                .query(UUID.class)
                .single();
        String currencyCode = jdbcClient.sql("""
                        SELECT currency_code FROM businesses
                        WHERE id = :businessId AND archived_at IS NULL
                        """)
                .param("businessId", user.businessId())
                .query(String.class)
                .single()
                .trim();

        UUID expenseId = jdbcClient.sql("""
                        INSERT INTO expenses (
                            business_id, branch_id, expense_date, category, description, payee,
                            amount, currency_code, payment_method, reference, notes, created_by
                        ) VALUES (
                            :businessId, :branchId, :expenseDate, :category, :description, :payee,
                            :amount, :currencyCode, :method, :reference, :notes, :createdBy
                        )
                        RETURNING id
                        """)
                .param("businessId", user.businessId())
                .param("branchId", branchId)
                .param("expenseDate", request.expenseDate())
                .param("category", request.category().trim())
                .param("description", request.description().trim())
                .param("payee", normalize(request.payee()))
                .param("amount", request.amount())
                .param("currencyCode", currencyCode)
                .param("method", request.paymentMethod())
                .param("reference", normalize(request.reference()))
                .param("notes", normalize(request.notes()))
                .param("createdBy", user.userId())
                .query(UUID.class)
                .single();
        UUID journalId = jdbcClient.sql("""
                        INSERT INTO journal_entries (
                            business_id, entry_date, source_type, source_id, description,
                            created_by, posted_at
                        ) VALUES (
                            :businessId, :entryDate, 'expense', :expenseId, :description,
                            :createdBy, now()
                        )
                        RETURNING id
                        """)
                .param("businessId", user.businessId())
                .param("entryDate", request.expenseDate())
                .param("expenseId", expenseId)
                .param("description", request.category().trim() + ": " + request.description().trim())
                .param("createdBy", user.userId())
                .query(UUID.class)
                .single();
        addJournalLine(user.businessId(), journalId, "OTHER_EXPENSES", request.amount(), BigDecimal.ZERO);
        addJournalLine(
                user.businessId(),
                journalId,
                request.paymentMethod().equals("cash") ? "CASH" : "BANK",
                BigDecimal.ZERO,
                request.amount());
        jdbcClient.sql("""
                        INSERT INTO audit_logs (
                            business_id, actor_user_id, action, entity_type, entity_id, result, details
                        ) VALUES (
                            :businessId, :userId, 'expense.created', 'expense', :expenseId, 'success',
                            jsonb_build_object('category', :category, 'amount', :amount, 'paymentMethod', :method)
                        )
                        """)
                .param("businessId", user.businessId())
                .param("userId", user.userId())
                .param("expenseId", expenseId)
                .param("category", request.category().trim())
                .param("amount", request.amount())
                .param("method", request.paymentMethod())
                .update();
        jdbcClient.sql("""
                        UPDATE idempotency_keys
                        SET response_status = 201, response_body = jsonb_build_object('expenseId', :expenseId)
                        WHERE business_id = :businessId
                          AND operation = 'record_expense'
                          AND idempotency_key = :key
                        """)
                .param("expenseId", expenseId.toString())
                .param("businessId", user.businessId())
                .param("key", idempotencyKey)
                .update();
        return get(user.businessId(), expenseId);
    }

    @Transactional(readOnly = true)
    public List<Expense> list(UUID businessId) {
        return jdbcClient.sql("""
                        SELECT id, expense_date, category, description, payee, amount,
                               currency_code, payment_method, reference, notes
                        FROM expenses
                        WHERE business_id = :businessId
                        ORDER BY expense_date DESC, created_at DESC
                        LIMIT 500
                        """)
                .param("businessId", businessId)
                .query((rs, row) -> new Expense(
                        rs.getObject("id", UUID.class),
                        rs.getObject("expense_date", LocalDate.class),
                        rs.getString("category"),
                        rs.getString("description"),
                        rs.getString("payee"),
                        rs.getBigDecimal("amount"),
                        rs.getString("currency_code").trim(),
                        rs.getString("payment_method"),
                        rs.getString("reference"),
                        rs.getString("notes")))
                .list();
    }

    @Transactional(readOnly = true)
    public Expense get(UUID businessId, UUID expenseId) {
        return jdbcClient.sql("""
                        SELECT id, expense_date, category, description, payee, amount,
                               currency_code, payment_method, reference, notes
                        FROM expenses
                        WHERE business_id = :businessId AND id = :expenseId
                        """)
                .param("businessId", businessId)
                .param("expenseId", expenseId)
                .query((rs, row) -> new Expense(
                        rs.getObject("id", UUID.class),
                        rs.getObject("expense_date", LocalDate.class),
                        rs.getString("category"),
                        rs.getString("description"),
                        rs.getString("payee"),
                        rs.getBigDecimal("amount"),
                        rs.getString("currency_code").trim(),
                        rs.getString("payment_method"),
                        rs.getString("reference"),
                        rs.getString("notes")))
                .optional()
                .orElseThrow(() -> new ExpenseNotFoundException("Expense was not found."));
    }

    private void addJournalLine(
            UUID businessId, UUID journalId, String accountCode, BigDecimal debit, BigDecimal credit) {
        int inserted = jdbcClient.sql("""
                        INSERT INTO journal_lines (
                            business_id, journal_entry_id, account_id, debit, credit
                        )
                        SELECT :businessId, :journalId, id, :debit, :credit
                        FROM accounts
                        WHERE business_id = :businessId AND code = :accountCode AND is_active
                        """)
                .param("businessId", businessId)
                .param("journalId", journalId)
                .param("debit", debit)
                .param("credit", credit)
                .param("accountCode", accountCode)
                .update();
        if (inserted != 1) {
            throw new IllegalStateException("Required account mapping is missing: " + accountCode);
        }
    }

    private String requestHash(ExpenseRequest request) {
        String value = request.expenseDate() + "|" + request.category().trim() + "|"
                + request.description().trim() + "|" + normalize(request.payee()) + "|"
                + request.amount().stripTrailingZeros().toPlainString() + "|" + request.paymentMethod()
                + "|" + normalize(request.reference()) + "|" + normalize(request.notes());
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record Expense(
            UUID id,
            LocalDate expenseDate,
            String category,
            String description,
            String payee,
            BigDecimal amount,
            String currencyCode,
            String paymentMethod,
            String reference,
            String notes) {
    }

    private record IdempotentExpense(String requestHash, String expenseId) {
    }
}
