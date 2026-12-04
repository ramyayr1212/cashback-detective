package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.Format;
import static org.assertj.core.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

class UploadSecurityTest {
    @TempDir Path directory;
    private final StatementParser parser = new StatementParser(20);

    @Test
    void statementDescriptionRedactsFictionalCardStringsAcrossHorizontalSeparators() {
        var masked = StatementParser.mask("Synthetic QA 0000\t1111\u00a02222\u20113333 qa@example.invalid");
        assertThat(masked).isEqualTo("Synthetic QA [masked] [masked]");
    }

    @Test
    void oversizedDescriptionRequiresReviewBeforeRedaction() throws Exception {
        Path csv = directory.resolve("fictional.csv");
        String row = "2026-11-10,,Synthetic " + "0".repeat(1001) + ",100.00,PURCHASE,QA_LIMIT";
        Files.writeString(csv, StatementParserTest.HEADER + "\n" + row);
        assertThat(parser.parse(csv, Format.CSV)).singleElement().satisfies(parsed -> {
            assertThat(parsed.entry()).isNull();
            assertThat(parsed.warning()).isEqualTo("ROW_REVIEW_REQUIRED");
        });
    }

    @Test
    void submittedPathLikeFilenameCannotSelectTheQuarantineDestination() throws Exception {
        var quarantine = new Quarantine(directory, 256);
        var id = UUID.randomUUID();
        byte[] contents = "synthetic header".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        quarantine.stage(id, UUID.randomUUID(),
                new MockMultipartFile("file", "../fictional.csv", "text/csv", contents));
        assertThat(quarantine.path(id).getParent()).isEqualTo(directory.resolve("quarantine"));
        assertThat(quarantine.path(id)).hasBinaryContent(contents);
        assertThat(directory.resolve("fictional.csv")).doesNotExist();
        quarantine.remove(id);
        assertThat(quarantine.path(id)).doesNotExist();
    }

    @Test
    void intakeRejectsOversizedInputBeforeSavingIt() throws Exception {
        var quarantine = new Quarantine(directory, 64);
        var id = UUID.randomUUID();
        assertThatThrownBy(() -> quarantine.stage(id, UUID.randomUUID(),
                new MockMultipartFile("file", "fictional.csv", "text/csv", new byte[65])))
                .isInstanceOfSatisfying(ApiError.class, failure -> {
                    assertThat(failure.status).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
                    assertThat(failure.code).isEqualTo("UPLOAD_LIMIT");
                });
        assertThat(quarantine.path(id)).doesNotExist();
    }

    @Test
    void tinyOverPageLimitPdfIsRejectedBeforeTextExtraction() throws Exception {
        Path pdf = directory.resolve("fictional.pdf");
        try (var document = new PDDocument()) {
            for (int page = 0; page < 26; page++) {
                document.addPage(new PDPage());
            }
            document.save(pdf.toFile());
        }
        assertThatThrownBy(() -> parser.parse(pdf, Format.PDF))
                .isInstanceOf(IOException.class).hasMessage("UNSUPPORTED_PDF");
    }

    @Test
    void workbookArchiveEntryLimitRejectsManyTinyParts() throws Exception {
        Path archive = directory.resolve("fictional.xlsx");
        try (var stream = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (int i = 0; i < 129; i++) {
                stream.putNextEntry(new ZipEntry("synthetic-part-" + i));
                stream.write(0);
                stream.closeEntry();
            }
        }
        assertThatThrownBy(() -> parser.parse(archive, Format.XLSX))
                .isInstanceOf(IOException.class).hasMessage("UNSUPPORTED_WORKBOOK");
    }
}
