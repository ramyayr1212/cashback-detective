package com.cashbackdetective;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ReconciliationReportTest {
    @ParameterizedTest
    @ValueSource(strings = {"=1+2", " +1", "\tPlain", "\nPlain", "\rPlain", "@SUM(1)", "-1+2", "\u00a0=1", "\u200b＋1"})
    void csvWriterNeutralizesFormulaLikeCells(String value) throws Exception {
        var row = new ReconciliationReport.Row("Synthetic canary", value);
        var section = new ReconciliationReport.Section("Verification", List.of(row));
        var csv = ReconciliationReport.render(ReconciliationReport.Format.CSV, List.of(section));
        try (var parsed = org.apache.commons.csv.CSVFormat.RFC4180.parse(
                new java.io.StringReader(new String(csv.bytes(), StandardCharsets.UTF_8)))) {
            assertThat(parsed.getRecords().get(1).get(2)).isEqualTo("'" + value);
        }
    }
}
