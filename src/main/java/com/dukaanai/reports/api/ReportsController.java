package com.dukaanai.reports.api;

import com.dukaanai.reports.application.ReportsService;
import com.dukaanai.security.AuthenticatedBusinessUser;
import com.dukaanai.common.pdf.PdfDownloadResponse;
import com.dukaanai.common.pdf.PdfTableDocument;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportsController {

    private final ReportsService reportsService;
    private final PdfTableDocument pdfTableDocument;

    public ReportsController(ReportsService reportsService, PdfTableDocument pdfTableDocument) {
        this.reportsService = reportsService;
        this.pdfTableDocument = pdfTableDocument;
    }

    @GetMapping("/dashboard")
    public ReportsService.Dashboard dashboard(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {
        return reportsService.dashboard(user.businessId(), fromDate, toDate);
    }

    @GetMapping(value = "/dashboard/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> dashboardPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "false") boolean inline) {
        ReportsService.Dashboard report = reportsService.dashboard(user.businessId(), fromDate, toDate);
        byte[] pdf = pdfTableDocument.render(
                "Dashboard report",
                List.of("Metric", "Value"),
                List.of(
                        pdfTableDocument.row("Period", report.fromDate() + " to " + report.toDate()),
                        pdfTableDocument.row("Sales total", twoDecimalPlaces(report.sales().grandTotal())),
                        pdfTableDocument.row("Sales collected", twoDecimalPlaces(report.sales().amountPaid())),
                        pdfTableDocument.row("Sales outstanding", twoDecimalPlaces(report.sales().outstanding())),
                        pdfTableDocument.row("Purchase total", twoDecimalPlaces(report.purchases().grandTotal())),
                        pdfTableDocument.row("Purchases paid", twoDecimalPlaces(report.purchases().amountPaid())),
                        pdfTableDocument.row("Purchases outstanding", twoDecimalPlaces(report.purchases().outstanding())),
                        pdfTableDocument.row("Receivables", twoDecimalPlaces(report.receivables())),
                        pdfTableDocument.row("Payables", twoDecimalPlaces(report.payables())),
                        pdfTableDocument.row("Stock lines in stock", report.stockLinesInStock())));
        return PdfDownloadResponse.of(pdf, "dashboard-report.pdf", inline);
    }

    @GetMapping("/sales")
    public ReportsService.InvoiceTotals sales(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {
        return reportsService.sales(user.businessId(), fromDate, toDate);
    }

    @GetMapping(value = "/sales/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> salesPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "false") boolean inline) {
        ReportsService.InvoiceTotals totals = reportsService.sales(user.businessId(), fromDate, toDate);
        byte[] pdf = invoiceTotalsPdf("Sales report", totals);
        return PdfDownloadResponse.of(pdf, "sales-report.pdf", inline);
    }

    @GetMapping("/purchases")
    public ReportsService.InvoiceTotals purchases(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {
        return reportsService.purchases(user.businessId(), fromDate, toDate);
    }

    @GetMapping(value = "/purchases/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> purchasesPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "false") boolean inline) {
        ReportsService.InvoiceTotals totals = reportsService.purchases(user.businessId(), fromDate, toDate);
        byte[] pdf = invoiceTotalsPdf("Purchases report", totals);
        return PdfDownloadResponse.of(pdf, "purchases-report.pdf", inline);
    }

    @GetMapping("/receivables")
    public java.util.List<ReportsService.PartyBalance> receivables(
            @AuthenticationPrincipal AuthenticatedBusinessUser user) {
        return reportsService.receivables(user.businessId());
    }

    @GetMapping(value = "/receivables/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> receivablesPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<ReportsService.PartyBalance> balances = reportsService.receivables(user.businessId());
        byte[] pdf = pdfTableDocument.render(
                "Receivables report",
                List.of("Customer", "Open invoices", "Outstanding"),
                balances.stream().map(balance -> pdfTableDocument.row(
                        balance.partyName(), balance.invoiceCount(), balance.outstanding())).toList());
        return PdfDownloadResponse.of(pdf, "receivables-report.pdf", inline);
    }

    @GetMapping("/payables")
    public java.util.List<ReportsService.PartyBalance> payables(
            @AuthenticationPrincipal AuthenticatedBusinessUser user) {
        return reportsService.payables(user.businessId());
    }

    @GetMapping(value = "/payables/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> payablesPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<ReportsService.PartyBalance> balances = reportsService.payables(user.businessId());
        byte[] pdf = pdfTableDocument.render(
                "Payables report",
                List.of("Supplier", "Open invoices", "Outstanding"),
                balances.stream().map(balance -> pdfTableDocument.row(
                        balance.partyName(), balance.invoiceCount(), balance.outstanding())).toList());
        return PdfDownloadResponse.of(pdf, "payables-report.pdf", inline);
    }

    @GetMapping("/stock")
    public java.util.List<ReportsService.StockBalance> stock(
            @AuthenticationPrincipal AuthenticatedBusinessUser user) {
        return reportsService.stock(user.businessId());
    }

    @GetMapping(value = "/stock/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> stockPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<ReportsService.StockBalance> balances = reportsService.stock(user.businessId());
        byte[] pdf = pdfTableDocument.render(
                "Stock report",
                List.of("Product", "SKU", "Warehouse", "Quantity"),
                balances.stream().map(balance -> pdfTableDocument.row(
                        balance.productName(), balance.sku(), balance.warehouseName(),
                        twoDecimalPlaces(balance.quantity()))).toList());
        return PdfDownloadResponse.of(pdf, "stock-report.pdf", inline);
    }

    private byte[] invoiceTotalsPdf(String title, ReportsService.InvoiceTotals totals) {
        return pdfTableDocument.render(
                title,
                List.of("Metric", "Value"),
                List.of(
                        pdfTableDocument.row("Invoice count", totals.invoiceCount()),
                        pdfTableDocument.row("Subtotal", twoDecimalPlaces(totals.subtotal())),
                        pdfTableDocument.row("Tax", twoDecimalPlaces(totals.taxTotal())),
                        pdfTableDocument.row("Grand total", twoDecimalPlaces(totals.grandTotal())),
                        pdfTableDocument.row("Paid", twoDecimalPlaces(totals.amountPaid())),
                        pdfTableDocument.row("Outstanding", twoDecimalPlaces(totals.outstanding()))));
    }

    private String twoDecimalPlaces(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
