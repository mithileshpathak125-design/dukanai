package com.dukaanai.common.pdf;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

@Component
public class PdfTableDocument {

    private static final float MARGIN = 36;
    private static final float TITLE_SIZE = 16;
    private static final float TEXT_SIZE = 8;
    private static final float ROW_HEIGHT = 18;

    public List<String> row(Object... values) {
        return java.util.Arrays.stream(values)
                .map(value -> value == null ? "" : value.toString())
                .toList();
    }

    public byte[] render(String title, List<String> headers, List<List<String>> rows) {
        if (headers.isEmpty()) {
            throw new IllegalArgumentException("A PDF table requires at least one column.");
        }
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDRectangle pageSize = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
            float columnWidth = (pageSize.getWidth() - MARGIN * 2) / headers.size();
            PDPage page = new PDPage(pageSize);
            document.addPage(page);
            PDPageContentStream stream = new PDPageContentStream(document, page);
            float y = drawPageHeading(stream, bold, regular, title, pageSize, headers, columnWidth);
            for (List<String> row : rows) {
                if (y < MARGIN + ROW_HEIGHT) {
                    stream.close();
                    page = new PDPage(pageSize);
                    document.addPage(page);
                    stream = new PDPageContentStream(document, page);
                    y = drawPageHeading(stream, bold, regular, title, pageSize, headers, columnWidth);
                }
                for (int column = 0; column < headers.size(); column++) {
                    String value = column < row.size() ? row.get(column) : "";
                    drawText(
                            stream,
                            regular,
                            TEXT_SIZE,
                            MARGIN + column * columnWidth,
                            y,
                            fit(value, regular, TEXT_SIZE, columnWidth - 8));
                }
                y -= ROW_HEIGHT;
                drawRule(stream, MARGIN, y + 7, pageSize.getWidth() - MARGIN);
            }
            if (rows.isEmpty()) {
                drawText(stream, regular, TEXT_SIZE, MARGIN, y, "No records found.");
            }
            stream.close();
            document.save(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new PdfDocumentGenerationException("Unable to generate the PDF document.", exception);
        }
    }

    private float drawPageHeading(
            PDPageContentStream stream,
            PDType1Font bold,
            PDType1Font regular,
            String title,
            PDRectangle pageSize,
            List<String> headers,
            float columnWidth) throws IOException {
        float y = pageSize.getHeight() - MARGIN;
        drawText(stream, bold, TITLE_SIZE, MARGIN, y, fit(title, bold, TITLE_SIZE, pageSize.getWidth() - MARGIN * 2));
        y -= 18;
        drawText(stream, regular, 8, MARGIN, y, "Generated " + java.time.OffsetDateTime.now());
        y -= 20;
        for (int column = 0; column < headers.size(); column++) {
            drawText(
                    stream,
                    bold,
                    TEXT_SIZE,
                    MARGIN + column * columnWidth,
                    y,
                    fit(headers.get(column), bold, TEXT_SIZE, columnWidth - 8));
        }
        y -= 7;
        drawRule(stream, MARGIN, y, pageSize.getWidth() - MARGIN);
        return y - 11;
    }

    private void drawText(
            PDPageContentStream stream, PDType1Font font, float size, float x, float y, String text) throws IOException {
        stream.beginText();
        stream.setFont(font, size);
        stream.newLineAtOffset(x, y);
        stream.showText(safePdfText(text));
        stream.endText();
    }

    private void drawRule(PDPageContentStream stream, float startX, float y, float endX) throws IOException {
        stream.moveTo(startX, y);
        stream.lineTo(endX, y);
        stream.stroke();
    }

    private String fit(String value, PDType1Font font, float size, float width) throws IOException {
        String text = safePdfText(Objects.toString(value, ""));
        if (font.getStringWidth(text) * size / 1000 <= width) {
            return text;
        }
        String suffix = "...";
        while (!text.isEmpty() && font.getStringWidth(text + suffix) * size / 1000 > width) {
            text = text.substring(0, text.length() - 1);
        }
        return text + suffix;
    }

    private String safePdfText(String text) {
        return text == null ? "" : text.replaceAll("[^\\x20-\\x7E]", "?");
    }
}
