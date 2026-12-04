package com.cashbackdetective;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

final class ReportPdf implements AutoCloseable {
    private static final float LEFT = 42;
    private static final float RIGHT = PDRectangle.A4.getWidth() - LEFT;
    private static final float TOP = PDRectangle.A4.getHeight() - LEFT;
    private static final float VALUE_X = 221;
    private static final float BODY_SIZE = 9.5f;
    private final PDDocument document;
    private final PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private PDPageContentStream content;
    private float y;

    private ReportPdf(PDDocument document) {
        this.document = document;
    }

    static void write(List<ReconciliationReport.Section> sections, OutputStream output) throws IOException {
        try (var document = new PDDocument()) {
            document.getDocumentInformation().setTitle("Cashback Detective - Reconciliation report");
            document.getDocumentInformation().setSubject("Masked billing-cycle evidence");
            document.getDocumentCatalog().setLanguage("en-IN");
            try (var writer = new ReportPdf(document)) {
                writer.page(false);
                for (var section : sections) {
                    writer.section(section);
                }
            }
            document.save(output);
        }
    }

    private void page(boolean continued) throws IOException {
        close();
        var page = new PDPage(PDRectangle.A4);
        document.addPage(page);
        content = new PDPageContentStream(document, page);
        content.setNonStrokingColor(0.04f, 0.33f, 0.24f);
        content.addRect(LEFT, TOP - 4, RIGHT - LEFT, 4);
        content.fill();
        text(bold, 11, LEFT, TOP - 24, "CASHBACK DETECTIVE");
        text(bold, 22, LEFT, TOP - 55, continued ? "Reconciliation report / continued" : "Reconciliation report");
        text(regular, 9, LEFT, 29, "Cashback Detective  |  Private financial summary");
        text(regular, 9, RIGHT - 46, 29, "Page " + document.getNumberOfPages());
        y = TOP - 83;
    }

    private void section(ReconciliationReport.Section section) throws IOException {
        if (y < 122) {
            page(true);
        }
        heading(section.title());
        for (var row : section.rows()) {
            var lines = wrap(row.value());
            float height = lines.size() * 13 + 6;
            if (y - height < 48) {
                page(true);
                heading(section.title() + " (continued)");
            }
            text(bold, BODY_SIZE, LEFT + 7, y - 12, row.label());
            for (int i = 0; i < lines.size(); i++) {
                text(regular, BODY_SIZE, VALUE_X, y - 12 - i * 13, lines.get(i));
            }
            y -= height;
            content.setStrokingColor(0.84f, 0.89f, 0.86f);
            content.moveTo(LEFT, y);
            content.lineTo(RIGHT, y);
            content.stroke();
        }
        y -= 13;
    }

    private void heading(String title) throws IOException {
        content.setNonStrokingColor(0.88f, 0.95f, 0.91f);
        content.addRect(LEFT, y - 22, RIGHT - LEFT, 22);
        content.fill();
        text(bold, 11, LEFT + 7, y - 15, title);
        y -= 22;
    }

    private List<String> wrap(String value) throws IOException {
        var lines = new ArrayList<String>();
        var current = "";
        for (String word : value.split(" ")) {
            String next = current.isEmpty() ? word : current + " " + word;
            if (!current.isEmpty() && regular.getStringWidth(next) * BODY_SIZE / 1000 > RIGHT - VALUE_X - 8) {
                lines.add(current);
                current = word;
            } else {
                current = next;
            }
        }
        lines.add(current);
        return lines;
    }

    private void text(PDType1Font font, float size, float x, float baseline, String value) throws IOException {
        content.beginText();
        content.setNonStrokingColor(0.08f, 0.17f, 0.13f);
        content.setFont(font, size);
        content.newLineAtOffset(x, baseline);
        content.showText(value);
        content.endText();
    }

    @Override
    public void close() throws IOException {
        if (content != null) {
            content.close();
            content = null;
        }
    }
}
