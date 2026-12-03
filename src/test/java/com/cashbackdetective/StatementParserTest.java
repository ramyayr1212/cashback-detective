package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.*;
import static org.assertj.core.api.Assertions.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StatementParserTest {
    static final String HEADER = "posted_on,purchase_on,description,amount,kind,reference";
    static final String ROW = "2026-11-09,2026-11-08,Synthetic Books,100.10,PURCHASE,demo_1";

    @TempDir Path directory;
    private final StatementParser parser = new StatementParser(20);

    @Test
    void csvPreservesExactMoneyAndMasksContactText() throws Exception {
        Path file = directory.resolve("sample.csv");
        Files.writeString(file, HEADER + "\n" + ROW + "\n2026-11-11,,demo@example.invalid,-5.00,CASHBACK_CREDIT,demo_2\n");
        var entries = parser.parse(file, Format.CSV);
        assertThat(entries).hasSize(2);
        assertThat(entries.getFirst().entry().signedAmount()).isEqualByComparingTo("100.10");
        assertThat(entries.getLast().entry().description()).isEqualTo("[masked]");
        assertThat(entries.getLast().entry().signedAmount()).isEqualByComparingTo("-5.00");
    }

    @Test
    void xlsxExtractsNumericAmountsWithoutBinaryArithmetic() throws Exception {
        Path file = workbook(false);
        assertThat(parser.parse(file, Format.XLSX).getFirst().entry().signedAmount()).isEqualByComparingTo("100.10");
    }

    @Test
    void xlsxRejectsFormulas() throws Exception {
        Path file = workbook(true);
        assertThatThrownBy(() -> parser.parse(file, Format.XLSX)).isInstanceOf(IOException.class);
    }

    @Test
    void textPdfPreservesPageProvenance() throws Exception {
        Path file = directory.resolve("sample.pdf");
        try (var document = new PDDocument()) {
            var page = new PDPage();
            document.addPage(page);
            try (var stream = new PDPageContentStream(document, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.COURIER), 8);
                stream.setLeading(12);
                stream.newLineAtOffset(40, 700);
                stream.showText(HEADER.replace(',', '|'));
                stream.newLine();
                stream.showText(ROW.replace(',', '|'));
                stream.endText();
            }
            document.save(file.toFile());
        }
        assertThat(parser.parse(file, Format.PDF)).singleElement().satisfies(row -> {
            assertThat(row.locator()).isEqualTo("pdf:1:2");
            assertThat(row.entry().signedAmount()).isEqualByComparingTo("100.10");
        });
    }

    @Test
    void malformedRowsRequireReviewAndRowLimitIsEnforced() throws Exception {
        Path file = directory.resolve("sample.csv");
        Files.writeString(file, HEADER + "\n" + ROW + "\n2026-11-11,,Synthetic credit,5.00,CASHBACK_CREDIT,demo_2\n");
        assertThat(parser.parse(file, Format.CSV).getLast().warning()).isEqualTo("ROW_REVIEW_REQUIRED");
        assertThatThrownBy(() -> new StatementParser(1).parse(file, Format.CSV))
                .isInstanceOf(IOException.class).hasMessage("ROW_LIMIT");
    }

    private Path workbook(boolean formula) throws Exception {
        Path file = directory.resolve("sample.xlsx");
        try (var workbook = new XSSFWorkbook(); var output = Files.newOutputStream(file)) {
            var sheet = workbook.createSheet();
            var header = sheet.createRow(0);
            var row = sheet.createRow(1);
            var labels = HEADER.split(",");
            var values = ROW.split(",");
            for (int i = 0; i < labels.length; i++) {
                header.createCell(i).setCellValue(labels[i]);
                row.createCell(i).setCellValue(values[i]);
            }
            if (formula) {
                row.getCell(3).setCellFormula("50+50");
            } else {
                row.getCell(3).setCellValue(100.1);
            }
            workbook.write(output);
        }
        return file;
    }
}
