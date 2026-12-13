package com.dukaanai.common.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.junit.jupiter.api.Test;

class PdfTableDocumentTests {

    @Test
    void rendersPrintablePdfTable() {
        PdfTableDocument generator = new PdfTableDocument();

        byte[] pdf = generator.render(
                "Products",
                List.of("SKU", "Product"),
                List.of(generator.row("SKU-1", "Sample product")));

        String header = new String(pdf, 0, Math.min(pdf.length, 8), StandardCharsets.US_ASCII);
        assertTrue(header.startsWith("%PDF-"));
    }

    @Test
    void paginatesLongExports() throws Exception {
        PdfTableDocument generator = new PdfTableDocument();
        List<List<String>> rows = java.util.stream.IntStream.range(0, 100)
                .mapToObj(index -> generator.row("SKU-" + index, "Product " + index))
                .toList();

        byte[] pdf = generator.render("Products", List.of("SKU", "Product"), rows);

        try (var document = Loader.loadPDF(pdf)) {
            assertEquals(4, document.getNumberOfPages());
        }
    }
}
