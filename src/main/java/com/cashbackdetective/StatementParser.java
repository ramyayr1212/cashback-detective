package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.*;
import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;
import org.apache.commons.csv.CSVFormat;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class StatementParser {
    private static final List<String> HEADER = List.of("posted_on", "purchase_on", "description", "amount", "kind", "reference");
    private static final Pattern SENSITIVE = Pattern.compile("(?<![0-9])(?:[0-9][\\p{Zs}\\p{Pd}\\p{Cf}]*+){12,}[0-9](?![0-9])|[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}");
    private static final Pattern MONEY = Pattern.compile("-?(?:0|[1-9][0-9]{0,16})(?:\\.[0-9]{1,2})?");
    private static final int MAX_RAW_DESCRIPTION = 1000;
    private final int limit;

    StatementParser(@Value("${cashback.max-import-rows}") int limit) {
        if (limit < 1 || limit > 1000) {
            throw new IllegalArgumentException("Import row limit must be between 1 and 1000");
        }
        this.limit = limit;
    }

    List<ParsedRow> parse(Path file, Format format) throws IOException {
        List<ParsedRow> rows = switch (format) {
            case CSV -> csv(file);
            case XLSX -> excel(file);
            case PDF -> pdf(file);
        };
        if (rows.isEmpty()) {
            throw new IOException("NO_ROWS");
        }
        return rows;
    }

    private List<ParsedRow> csv(Path file) throws IOException {
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return readCsv(reader);
        }
    }

    List<ParsedRow> bundledCsv(java.io.InputStream input) throws IOException {
        return readCsv(new java.io.InputStreamReader(input, StandardCharsets.UTF_8));
    }

    private List<ParsedRow> readCsv(java.io.Reader reader) throws IOException {
        try (var parser = CSVFormat.RFC4180.parse(reader)) {
            var iterator = parser.iterator();
            if (!iterator.hasNext()) {
                throw new IOException("UNSUPPORTED_LAYOUT");
            }
            var header = new ArrayList<>(iterator.next().toList());
            header.set(0, header.getFirst().replaceFirst("^\uFEFF", ""));
            verifyHeader(header);
            var rows = new ArrayList<ParsedRow>();
            while (iterator.hasNext()) {
                var row = iterator.next();
                append(rows, "csv:" + row.getRecordNumber(), row.toList());
            }
            return rows;
        }
    }

    private List<ParsedRow> excel(Path file) throws IOException {
        validateWorkbookArchive(file);
        try (var stream = Files.newInputStream(file); var workbook = new XSSFWorkbook(stream)) {
            if (workbook.getNumberOfSheets() != 1 || !workbook.getExternalLinksTable().isEmpty()) {
                throw new IOException("UNSUPPORTED_LAYOUT");
            }
            var rows = new ArrayList<ParsedRow>();
            var sheet = workbook.getSheetAt(0);
            verifyHeader(cells(sheet.getRow(0)));
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                if (i > limit) {
                    throw new IOException("ROW_LIMIT");
                }
                var row = sheet.getRow(i);
                if (row != null) {
                    append(rows, "xlsx:" + (i + 1), cells(row));
                }
            }
            return rows;
        }
    }

    private static void validateWorkbookArchive(Path file) throws IOException {
        try (var input = new ZipInputStream(Files.newInputStream(file))) {
            int entries = 0;
            long expanded = 0;
            byte[] buffer = new byte[8192];
            for (var entry = input.getNextEntry(); entry != null; entry = input.getNextEntry()) {
                String name = entry.getName().toLowerCase(Locale.ROOT);
                if (++entries > 128 || name.contains("vbaproject") || name.contains("embeddings/")) {
                    throw new IOException("UNSUPPORTED_WORKBOOK");
                }
                for (int read; (read = input.read(buffer)) != -1;) {
                    expanded += read;
                    if (expanded > 24_000_000) {
                        throw new IOException("WORKBOOK_LIMIT");
                    }
                }
            }
        }
    }

    private static List<String> cells(Row row) throws IOException {
        if (row == null || row.getLastCellNum() > HEADER.size()) {
            return List.of();
        }
        var values = new ArrayList<String>();
        for (int column = 0; column < HEADER.size(); column++) {
            var cell = row.getCell(column, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
            if (cell == null) {
                values.add("");
            } else if (cell.getCellType() == CellType.STRING) {
                values.add(cell.getStringCellValue());
            } else if (cell.getCellType() == CellType.NUMERIC && column == 3) {
                values.add(org.apache.poi.ss.util.NumberToTextConverter.toText(cell.getNumericCellValue()));
            } else if (cell.getCellType() == CellType.FORMULA) {
                throw new IOException("FORMULA_UNSUPPORTED");
            } else {
                return List.of();
            }
        }
        return values;
    }

    private List<ParsedRow> pdf(Path file) throws IOException {
        try (var document = Loader.loadPDF(file.toFile())) {
            if (document.isEncrypted() || document.getNumberOfPages() > 25 ||
                    document.getDocumentCatalog().getOpenAction() != null ||
                    document.getDocumentCatalog().getNames() != null) {
                throw new IOException("UNSUPPORTED_PDF");
            }
            for (PDPage page : document.getPages()) {
                if (!page.getAnnotations().isEmpty()) {
                    throw new IOException("UNSUPPORTED_PDF");
                }
            }
            var stripper = new PDFTextStripper();
            var rows = new ArrayList<ParsedRow>();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                var text = new BoundedWriter();
                stripper.writeText(document, text);
                var lines = text.toString().lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
                if (lines.isEmpty()) {
                    throw new IOException("UNSUPPORTED_LAYOUT");
                }
                verifyHeader(Arrays.asList(lines.getFirst().split("\\|", -1)));
                for (int i = 1; i < lines.size(); i++) {
                    append(rows, "pdf:" + page + ":" + (i + 1), Arrays.asList(lines.get(i).split("\\|", -1)));
                }
            }
            return rows;
        }
    }

    private static final class BoundedWriter extends Writer {
        private final StringBuilder text = new StringBuilder();

        @Override
        public void write(char[] chars, int offset, int length) throws IOException {
            if (length > 300_000 - text.length()) {
                throw new IOException("PDF_TEXT_LIMIT");
            }
            text.append(chars, offset, length);
        }

        @Override public void flush() {}
        @Override public void close() {}
        @Override public String toString() { return text.toString(); }
    }

    private static void verifyHeader(List<String> header) throws IOException {
        if (!HEADER.equals(header.stream().map(String::strip).toList())) {
            throw new IOException("UNSUPPORTED_LAYOUT");
        }
    }

    private void append(List<ParsedRow> rows, String locator, List<String> fields) throws IOException {
        if (rows.size() >= limit) {
            throw new IOException("ROW_LIMIT");
        }
        try {
            if (fields.size() != HEADER.size()) {
                throw new IllegalArgumentException();
            }
            rows.add(new ParsedRow(locator, normalize(fields.get(0), fields.get(1), fields.get(2),
                    fields.get(3), fields.get(4), fields.get(5)), null));
        } catch (IllegalArgumentException | DateTimeParseException error) {
            rows.add(new ParsedRow(locator, null, "ROW_REVIEW_REQUIRED"));
        }
    }

    static Entry normalize(String posted, String purchase, String description, String amount, String kind, String reference) {
        if (posted == null || amount == null || kind == null || description == null ||
                description.length() > MAX_RAW_DESCRIPTION ||
                !MONEY.matcher(amount.strip()).matches()) {
            throw new IllegalArgumentException();
        }
        var date = LocalDate.parse(posted.strip());
        var purchaseDate = purchase == null || purchase.isBlank() ? null : LocalDate.parse(purchase.strip());
        var category = Kind.valueOf(kind.strip());
        var money = new BigDecimal(amount.strip()).setScale(2);
        var label = mask(description);
        String trustedReference = reference == null || reference.isBlank() ? null : reference.strip();
        if (date.getYear() < 1 || date.getYear() > 9999 ||
                (purchaseDate != null && (purchaseDate.getYear() < 1 || purchaseDate.getYear() > 9999)) || label.isEmpty() || label.length() > 200 || money.signum() == 0 ||
                (category == Kind.PURCHASE && money.signum() < 0) ||
                ((category == Kind.CASHBACK_CREDIT || category == Kind.REFUND_CREDIT) && money.signum() > 0) ||
                (purchaseDate != null && purchaseDate.isAfter(date)) ||
                (trustedReference != null && (!trustedReference.matches("[A-Za-z0-9_-]{1,80}") ||
                        SENSITIVE.matcher(trustedReference).find()))) {
            throw new IllegalArgumentException();
        }
        return new Entry(date, purchaseDate, label, money, category, trustedReference);
    }

    static String mask(String text) {
        var normalized = text.replaceAll("\\p{Cntrl}", " ");
        return SENSITIVE.matcher(normalized).replaceAll("[masked]").strip();
    }
}
