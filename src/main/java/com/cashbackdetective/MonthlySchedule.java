package com.cashbackdetective;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;

record MonthlySchedule(boolean enabled, String zoneId, int monthlyDay, LocalTime localTime) {
    static final MonthlySchedule DEFAULT = new MonthlySchedule(false, "Asia/Kolkata", 7, LocalTime.of(9, 0));

    MonthlySchedule {
        if (zoneId == null || !ZoneId.getAvailableZoneIds().contains(zoneId)) {
            throw ApiError.invalid("INVALID_SCHEDULE_ZONE");
        }
    }

    Instant nextAfter(Instant instant) {
        var zone = ZoneId.of(zoneId);
        var month = YearMonth.from(instant.atZone(zone));
        var candidate = occurrence(month, zone);
        return candidate.isAfter(instant) ? candidate : occurrence(month.plusMonths(1), zone);
    }

    Instant following(Instant scheduled) {
        var zone = ZoneId.of(zoneId);
        return occurrence(YearMonth.from(scheduled.atZone(zone)).plusMonths(1), zone);
    }

    LocalDate dateAt(Instant instant) {
        return instant.atZone(ZoneId.of(zoneId)).toLocalDate();
    }

    static ReconModels.Period lastClosedCycle(LocalDate date, int anchor) {
        var end = date.withDayOfMonth(anchor);
        if (end.isAfter(date)) {
            end = end.minusMonths(1);
        }
        return new ReconModels.Period(end.minusMonths(1), end);
    }

    private Instant occurrence(YearMonth month, ZoneId zone) {
        return ZonedDateTime.of(month.atDay(monthlyDay), localTime, zone).toInstant();
    }
}
