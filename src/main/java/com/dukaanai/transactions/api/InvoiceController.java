package com.dukaanai.transactions.api;

import com.dukaanai.security.AuthenticatedBusinessUser;
import com.dukaanai.transactions.application.InvoiceService;
import com.dukaanai.transactions.application.InvoiceService.Invoice;
import com.dukaanai.common.pdf.PdfDownloadResponse;
import com.dukaanai.common.pdf.PdfTableDocument;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final PdfTableDocument pdfTableDocument;

    public InvoiceController(InvoiceService invoiceService, PdfTableDocument pdfTableDocument) {
        this.invoiceService = invoiceService;
        this.pdfTableDocument = pdfTableDocument;
    }

    @PostMapping("/sales/invoices")
    public Invoice createSalesInvoice(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @Valid @RequestBody SalesInvoiceRequest request) {
        return invoiceService.createSalesInvoice(user, request);
    }

    @GetMapping("/sales/invoices")
    public List<Invoice> listSalesInvoices(@AuthenticationPrincipal AuthenticatedBusinessUser user) {
        return invoiceService.listInvoices(user.businessId(), "sale");
    }

    @GetMapping(value = "/sales/invoices/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> salesInvoicesPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<Invoice> invoices = invoiceService.listInvoices(user.businessId(), "sale");
        byte[] pdf = pdfTableDocument.render(
                "Sales invoices",
                List.of("Invoice", "Date", "Due date", "Customer ID", "Status", "Total", "Paid"),
                invoices.stream().map(invoice -> pdfTableDocument.row(
                        invoice.invoiceNumber(),
                        invoice.documentDate(),
                        invoice.dueDate(),
                        invoice.partyId(),
                        invoice.status(),
                        invoice.currencyCode() + " " + invoice.grandTotal(),
                        invoice.currencyCode() + " " + invoice.amountPaid())).toList());
        return PdfDownloadResponse.of(pdf, "sales-invoices.pdf", inline);
    }

    @GetMapping("/sales/invoices/{invoiceId}")
    public Invoice getSalesInvoice(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID invoiceId) {
        return invoiceService.getInvoice(user.businessId(), invoiceId, "sale");
    }

    @PostMapping("/sales/invoices/{invoiceId}/post")
    public Invoice postSalesInvoice(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID invoiceId) {
        return invoiceService.postSalesInvoice(user, invoiceId);
    }

    @GetMapping(value = "/sales/invoices/{invoiceId}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> salesInvoicePdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID invoiceId,
            @RequestParam(defaultValue = "false") boolean inline) {
        Invoice invoice = invoiceService.getInvoice(user.businessId(), invoiceId, "sale");
        byte[] pdf = invoiceService.renderPdf(invoice);
        return PdfDownloadResponse.of(pdf, "sales-invoice-" + invoice.id() + ".pdf", inline);
    }

    @PostMapping("/purchases/invoices")
    public Invoice createPurchaseInvoice(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @Valid @RequestBody PurchaseInvoiceRequest request) {
        return invoiceService.createPurchaseInvoice(user, request);
    }

    @GetMapping("/purchases/invoices")
    public List<Invoice> listPurchaseInvoices(@AuthenticationPrincipal AuthenticatedBusinessUser user) {
        return invoiceService.listInvoices(user.businessId(), "purchase");
    }

    @GetMapping(value = "/purchases/invoices/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> purchaseInvoicesPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<Invoice> invoices = invoiceService.listInvoices(user.businessId(), "purchase");
        byte[] pdf = pdfTableDocument.render(
                "Purchase invoices",
                List.of("Reference", "Date", "Due date", "Supplier ID", "Status", "Total", "Paid"),
                invoices.stream().map(invoice -> pdfTableDocument.row(
                        invoice.invoiceNumber(),
                        invoice.documentDate(),
                        invoice.dueDate(),
                        invoice.partyId(),
                        invoice.status(),
                        invoice.currencyCode() + " " + invoice.grandTotal(),
                        invoice.currencyCode() + " " + invoice.amountPaid())).toList());
        return PdfDownloadResponse.of(pdf, "purchase-invoices.pdf", inline);
    }

    @GetMapping("/purchases/invoices/{invoiceId}")
    public Invoice getPurchaseInvoice(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID invoiceId) {
        return invoiceService.getInvoice(user.businessId(), invoiceId, "purchase");
    }

    @GetMapping(value = "/purchases/invoices/{invoiceId}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> purchaseInvoicePdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID invoiceId,
            @RequestParam(defaultValue = "false") boolean inline) {
        Invoice invoice = invoiceService.getInvoice(user.businessId(), invoiceId, "purchase");
        byte[] pdf = invoiceService.renderPdf(invoice);
        return PdfDownloadResponse.of(pdf, "purchase-invoice-" + invoice.id() + ".pdf", inline);
    }

    @PostMapping("/purchases/invoices/{invoiceId}/post")
    public Invoice postPurchaseInvoice(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID invoiceId) {
        return invoiceService.postPurchaseInvoice(user, invoiceId);
    }

    public record SalesInvoiceRequest(
            @NotNull UUID customerId,
            LocalDate invoiceDate,
            LocalDate dueDate,
            @Size(max = 1000) String notes,
            @NotNull @jakarta.validation.constraints.Size(min = 1, max = 100) List<@Valid SalesLineRequest> lines) {
    }

    public record SalesLineRequest(
            @NotNull UUID productId,
            @NotNull @DecimalMin(value = "0.000001") BigDecimal quantity,
            @DecimalMin("0") BigDecimal discountAmount) {
    }

    public record PurchaseInvoiceRequest(
            @NotNull UUID supplierId,
            LocalDate purchaseDate,
            LocalDate dueDate,
            @Size(max = 100) String supplierReference,
            @Size(max = 1000) String notes,
            @NotNull @jakarta.validation.constraints.Size(min = 1, max = 100)
            List<@Valid PurchaseLineRequest> lines) {
    }

    public record PurchaseLineRequest(
            @NotNull UUID productId,
            @NotNull @DecimalMin(value = "0.000001") BigDecimal quantity,
            @NotNull @DecimalMin("0") BigDecimal unitCost,
            @DecimalMin("0") BigDecimal discountAmount) {
    }
}
