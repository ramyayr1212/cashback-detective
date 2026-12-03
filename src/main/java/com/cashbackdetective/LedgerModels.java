package com.cashbackdetective;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

final class LedgerModels {
    private LedgerModels() {}

    enum Format { CSV, XLSX, PDF }
    enum Kind { PURCHASE, CASHBACK_CREDIT, REFUND_CREDIT, REVERSAL, OTHER }

    record Card(UUID id, String productKey, String nickname, String lastFour, String currency) {}
    record Statement(UUID id, UUID cardId, String format, String state, String warning, LocalDate startDate,
                     LocalDate endDateExclusive, boolean coverageComplete, int revision, long rowCount) {}
    record Entry(LocalDate postedOn, LocalDate purchaseOn, String description,
                 @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal signedAmount, Kind kind,
                 String issuerReference) {}
    record ParsedRow(String locator, Entry entry, String warning) {}
    record ReviewRow(UUID id, String locator, Entry entry, String warning, boolean excluded, UUID transactionId) {}
    record Transaction(UUID id, int revision, UUID sourceRowId, Entry entry) {}
    record Page<T>(List<T> items, String nextCursor) {}
}
