package com.dukaanai.expenses.api;

import com.dukaanai.common.pdf.PdfDownloadResponse;
import com.dukaanai.common.pdf.PdfTableDocument;
import com.dukaanai.expenses.application.ExpenseService;
import com.dukaanai.expenses.application.ExpenseService.Expense;
import com.dukaanai.security.AuthenticatedBusinessUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses")
public class ExpenseController {

    private final ExpenseService expenseService;
    private final PdfTableDocument pdfTableDocument;

    public ExpenseController(ExpenseService expenseService, PdfTableDocument pdfTableDocument) {
        this.expenseService = expenseService;
        this.pdfTableDocument = pdfTableDocument;
    }

    @PostMapping
    public Expense create(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 160) String idempotencyKey,
            @Valid @RequestBody ExpenseRequest request) {
        return expenseService.create(user, idempotencyKey, request);
    }

    @GetMapping
    public List<Expense> list(@AuthenticationPrincipal AuthenticatedBusinessUser user) {
        return expenseService.list(user.businessId());
    }

    @GetMapping(value = "/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> listPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<Expense> expenses = expenseService.list(user.businessId());
        byte[] pdf = pdfTableDocument.render(
                "Expenses",
                List.of("Date", "Category", "Description", "Payee", "Method", "Amount", "Reference"),
                expenses.stream().map(expense -> pdfTableDocument.row(
                        expense.expenseDate(),
                        expense.category(),
                        expense.description(),
                        expense.payee(),
                        expense.paymentMethod(),
                        expense.currencyCode() + " " + expense.amount(),
                        expense.reference())).toList());
        return PdfDownloadResponse.of(pdf, "expenses.pdf", inline);
    }

    public record ExpenseRequest(
            @NotNull LocalDate expenseDate,
            @NotBlank @Size(max = 120) String category,
            @NotBlank @Size(max = 500) String description,
            @Size(max = 200) String payee,
            @NotNull @DecimalMin(value = "0.0001") BigDecimal amount,
            @NotBlank @Pattern(regexp = "cash|bank|upi_manual") String paymentMethod,
            @Size(max = 120) String reference,
            @Size(max = 1000) String notes) {
    }
}
