package com.dukaanai.payments.api;

import com.dukaanai.payments.application.PaymentService;
import com.dukaanai.payments.application.PaymentService.Payment;
import com.dukaanai.common.pdf.PdfDownloadResponse;
import com.dukaanai.common.pdf.PdfTableDocument;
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
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService paymentService;
    private final PdfTableDocument pdfTableDocument;

    public PaymentController(PaymentService paymentService, PdfTableDocument pdfTableDocument) {
        this.paymentService = paymentService;
        this.pdfTableDocument = pdfTableDocument;
    }

    @PostMapping("/receipts")
    public Payment receipt(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 160) String idempotencyKey,
            @Valid @RequestBody PaymentRequest request) {
        return paymentService.record(user, idempotencyKey, "receipt", request);
    }

    @PostMapping("/outgoing")
    public Payment outgoing(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 160) String idempotencyKey,
            @Valid @RequestBody PaymentRequest request) {
        return paymentService.record(user, idempotencyKey, "payment", request);
    }

    @GetMapping
    public List<Payment> list(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate) {
        return paymentService.list(user.businessId(), fromDate, toDate);
    }

    @GetMapping(value = "/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> listPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<Payment> payments = paymentService.list(user.businessId(), fromDate, toDate);
        byte[] pdf = pdfTableDocument.render(
                "Payments",
                List.of("Date", "Type", "Party", "Method", "Reference", "Amount", "Allocated"),
                payments.stream().map(payment -> pdfTableDocument.row(
                        payment.paymentDate(),
                        payment.type(),
                        payment.partyName(),
                        payment.method(),
                        payment.reference(),
                        payment.currencyCode() + " " + payment.amount(),
                        payment.currencyCode() + " " + payment.allocatedAmount())).toList());
        return PdfDownloadResponse.of(pdf, "payments.pdf", inline);
    }

    @GetMapping("/{paymentId}")
    public Payment get(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID paymentId) {
        return paymentService.get(user.businessId(), paymentId);
    }

    @GetMapping(value = "/{paymentId}/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> paymentPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID paymentId,
            @RequestParam(defaultValue = "false") boolean inline) {
        Payment payment = paymentService.get(user.businessId(), paymentId);
        byte[] pdf = pdfTableDocument.render(
                "Payment details",
                List.of("Field", "Value"),
                List.of(
                        pdfTableDocument.row("Payment ID", payment.id()),
                        pdfTableDocument.row("Type", payment.type()),
                        pdfTableDocument.row("Party", payment.partyName()),
                        pdfTableDocument.row("Date", payment.paymentDate()),
                        pdfTableDocument.row("Method", payment.method()),
                        pdfTableDocument.row("Reference", payment.reference()),
                        pdfTableDocument.row("Status", payment.status()),
                        pdfTableDocument.row("Amount", payment.currencyCode() + " " + payment.amount()),
                        pdfTableDocument.row(
                                "Allocated", payment.currencyCode() + " " + payment.allocatedAmount())));
        return PdfDownloadResponse.of(pdf, "payment-" + payment.id() + ".pdf", inline);
    }

    public record PaymentRequest(
            @NotNull UUID partyId,
            @NotNull LocalDate paymentDate,
            @NotNull @DecimalMin(value = "0.0001") BigDecimal amount,
            @NotBlank @Pattern(regexp = "cash|bank|upi_manual|credit|other") String method,
            @Size(max = 120) String reference,
            @Size(max = 500) String notes,
            List<@Valid AllocationRequest> allocations) {
        public PaymentRequest {
            allocations = allocations == null ? List.of() : List.copyOf(allocations);
        }
    }

    public record AllocationRequest(
            @NotNull UUID invoiceId,
            @NotNull @DecimalMin(value = "0.0001") BigDecimal amount) {
    }
}
