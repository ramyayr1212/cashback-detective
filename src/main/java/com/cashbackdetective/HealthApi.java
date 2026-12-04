package com.cashbackdetective;

import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HealthApi {
    private final ApplicationAvailability availability;
    private final JdbcClient db;

    HealthApi(ApplicationAvailability availability, JdbcClient db) {
        this.availability = availability;
        this.db = db;
    }

    @GetMapping("/healthz")
    ResponseEntity<Void> health() {
        if (availability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC) {
            try {
                db.sql("select 1").query(Integer.class).single();
                return ResponseEntity.ok().cacheControl(CacheControl.noStore()).build();
            } catch (DataAccessException unavailable) {
                // Keep infrastructure detail out of the public probe.
            }
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).cacheControl(CacheControl.noStore()).build();
    }
}
