package com.cashbackdetective;

import java.time.Clock;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
class RequestBudgets {
    private static final int MAX_KEYS = 4096;
    private static final long WINDOW_SECONDS = 60;
    private record Window(long start, int attempts) {}
    private final Map<String, Window> windows = new HashMap<>();
    private final Clock clock;
    private final int loginClientLimit;
    private final int loginAccountLimit;
    private final int uploadLimit;
    private long nextSweep;

    RequestBudgets(Clock clock, @Value("${cashback.limits.login-client:30}") int loginClientLimit,
                   @Value("${cashback.limits.login-account:10}") int loginAccountLimit,
                   @Value("${cashback.limits.upload:10}") int uploadLimit) {
        if (loginClientLimit < 1 || loginAccountLimit < 1 || uploadLimit < 1) {
            throw new IllegalArgumentException("Request budget limits must be positive");
        }
        this.clock = clock;
        this.loginClientLimit = loginClientLimit;
        this.loginAccountLimit = loginAccountLimit;
        this.uploadLimit = uploadLimit;
    }

    synchronized void login(String address, String login) {
        charge("login-client:" + address, loginClientLimit);
        charge("login-account:" + login.toLowerCase(Locale.ROOT), loginAccountLimit);
    }

    synchronized void upload(String account) {
        charge("upload:" + account, uploadLimit);
    }

    synchronized void demo(String address) {
        charge("demo:" + address, 12);
    }

    synchronized void demoReconciliation(String account) {
        charge("demo-reconciliation:" + account, 12);
    }

    private void charge(String key, int limit) {
        long now = clock.instant().getEpochSecond();
        if (now >= nextSweep) {
            windows.values().removeIf(window -> now - window.start() >= WINDOW_SECONDS);
            nextSweep = now + WINDOW_SECONDS;
        }
        Window current = windows.get(key);
        if (current == null && windows.size() >= MAX_KEYS) {
            throw limited();
        }
        if (current == null || now - current.start() >= WINDOW_SECONDS) {
            windows.put(key, new Window(now, 1));
        } else {
            if (current.attempts() >= limit) {
                throw limited();
            }
            windows.put(key, new Window(current.start(), current.attempts() + 1));
        }
    }

    private static ApiError limited() {
        return new ApiError(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED");
    }
}
