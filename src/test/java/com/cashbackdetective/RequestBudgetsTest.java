package com.cashbackdetective;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RequestBudgetsTest {
    @Test
    void loginBudgetsLimitAccountsAndClientsAndRecoverAfterWindow() {
        var clock = new TestClock();
        var guard = new RequestBudgets(clock, 2, 1, 2);
        guard.login("loopback", "synthetic");
        assertThatThrownBy(() -> guard.login("other-loopback", "SYNTHETIC")).hasMessage("RATE_LIMITED");
        guard.login("loopback", "other-synthetic");
        assertThatThrownBy(() -> guard.login("loopback", "third-synthetic")).hasMessage("RATE_LIMITED");
        clock.instant = Instant.EPOCH.plusSeconds(60);
        guard.login("loopback", "synthetic");
    }

    @Test
    void uploadBudgetIsPerAccountAndExpires() {
        var clock = new TestClock();
        var guard = new RequestBudgets(clock, 2, 2, 2);
        guard.upload("synthetic");
        guard.upload("synthetic");
        assertThatThrownBy(() -> guard.upload("synthetic")).hasMessage("RATE_LIMITED");
        guard.upload("other-synthetic");
        clock.instant = Instant.EPOCH.plusSeconds(60);
        guard.upload("synthetic");
    }

    private static final class TestClock extends Clock {
        Instant instant = Instant.EPOCH;
        @Override public Instant instant() { return instant; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant, zone); }
    }
}
