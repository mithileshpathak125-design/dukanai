package com.dukaanai.accounting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountingService {

    private static final LocalDate EARLIEST_DATE = LocalDate.of(1900, 1, 1);
    private static final LocalDate LATEST_DATE = LocalDate.of(2999, 12, 31);

    private final JdbcClient jdbcClient;

    public AccountingService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional(readOnly = true)
    public List<TrialBalanceLine> trialBalance(UUID businessId, LocalDate fromDate, LocalDate toDate) {
        LocalDate from = fromDate == null ? EARLIEST_DATE : fromDate;
        LocalDate to = toDate == null ? LATEST_DATE : toDate;
        if (from.isAfter(to)) {
            throw new InvalidAccountingQueryException("fromDate cannot be after toDate.");
        }
        return jdbcClient.sql("""
                        SELECT a.id, a.code, a.name, a.account_type,
                               COALESCE(SUM(CASE WHEN e.id IS NOT NULL THEN l.debit ELSE 0 END), 0) AS debits,
                               COALESCE(SUM(CASE WHEN e.id IS NOT NULL THEN l.credit ELSE 0 END), 0) AS credits
                        FROM accounts a
                        LEFT JOIN journal_lines l
                          ON l.account_id = a.id AND l.business_id = a.business_id
                        LEFT JOIN journal_entries e
                          ON e.id = l.journal_entry_id AND e.business_id = l.business_id
                         AND e.status = 'posted' AND e.entry_date BETWEEN :fromDate AND :toDate
                        WHERE a.business_id = :businessId AND a.is_active
                        GROUP BY a.id, a.code, a.name, a.account_type
                        ORDER BY a.code
                        """)
                .param("businessId", businessId)
                .param("fromDate", from)
                .param("toDate", to)
                .query((rs, row) -> {
                    BigDecimal debits = rs.getBigDecimal("debits");
                    BigDecimal credits = rs.getBigDecimal("credits");
                    return new TrialBalanceLine(
                            rs.getObject("id", UUID.class),
                            rs.getString("code"),
                            rs.getString("name"),
                            rs.getString("account_type"),
                            debits,
                            credits,
                            debits.subtract(credits));
                })
                .list();
    }

    public record TrialBalanceLine(
            UUID accountId,
            String accountCode,
            String accountName,
            String accountType,
            BigDecimal debits,
            BigDecimal credits,
            BigDecimal netBalance) {
    }
}
