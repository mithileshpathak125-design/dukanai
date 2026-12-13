package com.dukaanai.transactions.application;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.dukaanai.transactions.application.InvoiceService.Invoice;
import com.dukaanai.transactions.application.InvoiceService.InvoiceLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import static org.mockito.Mockito.mock;

class InvoicePdfTests {

    @Test
    void invoicePdfIncludesAllLinesAcrossPages() throws Exception {
        InvoiceService invoiceService = new InvoiceService(mock(JdbcClient.class));
        List<InvoiceLine> lines = java.util.stream.IntStream.range(0, 41)
                .mapToObj(index -> new InvoiceLine(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "Item " + index,
                        BigDecimal.ONE,
                        BigDecimal.TEN,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.TEN,
                        BigDecimal.ZERO,
                        BigDecimal.TEN))
                .toList();
        Invoice invoice = new Invoice(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "2026-27",
                "INV-001",
                "posted",
                LocalDate.of(2026, 12, 1),
                null,
                UUID.randomUUID(),
                "INR",
                new BigDecimal("410"),
                BigDecimal.ZERO,
                null,
                lines);

        byte[] pdf = invoiceService.renderPdf(invoice);

        try (var document = Loader.loadPDF(pdf)) {
            assertEquals(2, document.getNumberOfPages());
        }
    }
}
