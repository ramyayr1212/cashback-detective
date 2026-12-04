package com.cashbackdetective;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ReportApi {
    private final LedgerRepository ledger;
    private final ReconciliationReport reports;

    ReportApi(LedgerRepository ledger, ReconciliationReport reports) {
        this.ledger = ledger;
        this.reports = reports;
    }

    @GetMapping("/api/v1/reports/reconciliation")
    ResponseEntity<byte[]> reconciliation(Authentication user, @RequestParam UUID runId,
            @RequestParam(defaultValue = "CSV") ReconciliationReport.Format format) throws IOException {
        var report = ReconciliationReport.render(format, reports.load(ledger.owner(user.getName()), runId));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(format == ReconciliationReport.Format.PDF ? MediaType.APPLICATION_PDF
                        : new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(report.filename()).build().toString())
                .body(report.bytes());
    }
}
