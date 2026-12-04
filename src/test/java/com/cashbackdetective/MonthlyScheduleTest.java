package com.cashbackdetective;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class MonthlyScheduleTest {
    @Test
    void defaultsUseKolkataLocalTimeAcrossUtcDateBoundary() {
        var schedule = new MonthlySchedule(true, "Asia/Kolkata", 1, LocalTime.of(0, 15));
        var march = Instant.parse("2026-02-28T18:45:00Z");
        assertThat(schedule.nextAfter(march.minusSeconds(1))).isEqualTo(march);
        assertThat(schedule.dateAt(march)).isEqualTo(LocalDate.parse("2026-03-01"));
        assertThat(schedule.nextAfter(march)).isEqualTo(Instant.parse("2026-03-31T18:45:00Z"));
        assertThat(schedule.following(march)).isEqualTo(schedule.nextAfter(march));
    }

    @Test
    void localMonthlyTimeFollowsDaylightSavingRules() {
        var schedule = new MonthlySchedule(true, "America/New_York", 8, LocalTime.of(2, 30));
        assertThat(schedule.nextAfter(Instant.parse("2026-03-01T00:00:00Z")))
                .isEqualTo(Instant.parse("2026-03-08T07:30:00Z"));
        assertThat(schedule.following(Instant.parse("2026-03-08T07:30:00Z")))
                .isEqualTo(Instant.parse("2026-04-08T06:30:00Z"));
    }

    @Test
    void choosesLastClosedBillingCycleAtAndBeforeAnchor() {
        var justBefore = MonthlySchedule.lastClosedCycle(LocalDate.parse("2026-02-16"), 17);
        var onAnchor = MonthlySchedule.lastClosedCycle(LocalDate.parse("2026-02-17"), 17);
        assertThat(justBefore).isEqualTo(new ReconModels.Period(LocalDate.parse("2025-12-17"), LocalDate.parse("2026-01-17")));
        assertThat(onAnchor).isEqualTo(new ReconModels.Period(LocalDate.parse("2026-01-17"), LocalDate.parse("2026-02-17")));
    }

    @Test
    void rejectsUnknownTimeZone() {
        assertThatThrownBy(() -> new MonthlySchedule(true, "Fictional/Zone", 7, LocalTime.NOON))
                .isInstanceOf(ApiError.class).hasMessage("INVALID_SCHEDULE_ZONE");
    }
}
