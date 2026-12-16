package com.dukaanai.accounting.api;

import com.dukaanai.accounting.application.AccountingService;
import com.dukaanai.accounting.application.AccountingService.TrialBalanceLine;
import com.dukaanai.common.pdf.PdfDownloadResponse;
import com.dukaanai.common.pdf.PdfTableDocument;
import com.dukaanai.security.AuthenticatedBusinessUser;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounting")
public class AccountingController {

    private final AccountingService accountingService;
    private final PdfTableDocument pdfTableDocument;

    public AccountingController(AccountingService accountingService, PdfTableDocument pdfTableDocument) {
        this.accountingService = accountingService;
        this.pdfTableDocument = pdfTableDocument;
    }

    @GetMapping("/trial-balance")
    public List<TrialBalanceLine> trialBalance(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {
        return accountingService.trialBalance(user.businessId(), fromDate, toDate);
    }

    @GetMapping(value = "/trial-balance/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> trialBalancePdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<TrialBalanceLine> lines = accountingService.trialBalance(user.businessId(), fromDate, toDate);
        byte[] pdf = pdfTableDocument.render(
                "Trial balance",
                List.of("Account", "Type", "Debits", "Credits", "Net balance"),
                lines.stream().map(line -> pdfTableDocument.row(
                        line.accountCode() + " — " + line.accountName(),
                        line.accountType(),
                        line.debits(),
                        line.credits(),
                        line.netBalance())).toList());
        return PdfDownloadResponse.of(pdf, "trial-balance.pdf", inline);
    }
}
