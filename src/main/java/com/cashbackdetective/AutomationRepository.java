package com.cashbackdetective;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class AutomationRepository {
    enum Status { SUCCEEDED, FAILED, INSUFFICIENT_INFORMATION }

    record Target(UUID owner, UUID card) {}
    record Slot(MonthlySchedule schedule, Instant nextRunAt, Instant retryAt) {
        boolean due(Instant now) {
            return schedule.enabled() && !nextRunAt.isAfter(now) && (retryAt == null || !retryAt.isAfter(now));
        }
    }
    record Execution(Instant scheduledAt, int attempt, Instant finishedAt, LocalDate cycleStart,
                     LocalDate cycleEndExclusive, LocalDate asOf, Status status, String errorCode, UUID runId) {}

    private final JdbcClient db;

    AutomationRepository(JdbcClient db) {
        this.db = db;
    }

    Optional<Slot> slot(Target target) {
        return db.sql("select * from reconciliation_schedule where owner_id=:owner and card_id=:card")
                .param("owner", target.owner()).param("card", target.card())
                .query((rs, index) -> new Slot(new MonthlySchedule(rs.getBoolean("enabled"),
                        rs.getString("zone_id"), rs.getInt("monthly_day"), rs.getObject("local_time", LocalTime.class)),
                        instant(rs, "next_run_at"), instant(rs, "retry_at"))).optional();
    }

    void save(Target target, MonthlySchedule schedule, Instant next) {
        db.sql("""
                insert into reconciliation_schedule(card_id,owner_id,enabled,zone_id,monthly_day,local_time,next_run_at)
                values(:card,:owner,:enabled,:zone,:day,:time,:next)
                on conflict(card_id) do update set enabled=excluded.enabled, zone_id=excluded.zone_id,
                    monthly_day=excluded.monthly_day,local_time=excluded.local_time,next_run_at=excluded.next_run_at,retry_at=null
                """).param("card", target.card()).param("owner", target.owner())
                .param("enabled", schedule.enabled()).param("zone", schedule.zoneId()).param("day", schedule.monthlyDay())
                .param("time", schedule.localTime()).param("next", timestamp(next)).update();
    }

    List<Target> due(Instant now) {
        return db.sql("""
                select owner_id,card_id from reconciliation_schedule where enabled and next_run_at<=:now
                    and (retry_at is null or retry_at<=:now)
                order by next_run_at,card_id limit 20
                """).param("now", timestamp(now)).query((rs, index) ->
                        new Target(rs.getObject("owner_id", UUID.class), rs.getObject("card_id", UUID.class))).list();
    }

    int nextAttempt(UUID card, Instant scheduled) {
        return db.sql("""
                select coalesce(max(attempt),0)+1 from reconciliation_execution
                where card_id=:card and scheduled_at=:scheduled
                """).param("card", card).param("scheduled", timestamp(scheduled)).query(Integer.class).single();
    }

    void finish(Target target, Execution execution, Instant next, Instant retry) {
        db.sql("""
                insert into reconciliation_execution(card_id,scheduled_at,attempt,finished_at,
                    cycle_start,cycle_end_exclusive,as_of,status,error_code,run_id)
                values(:card,:scheduled,:attempt,:finished,:start,:end,:asOf,:status,:error,:run)
                """).param("card", target.card()).param("scheduled", timestamp(execution.scheduledAt()))
                .param("attempt", execution.attempt()).param("finished", timestamp(execution.finishedAt()))
                .param("start", execution.cycleStart()).param("end", execution.cycleEndExclusive()).param("asOf", execution.asOf())
                .param("status", execution.status().name()).param("error", execution.errorCode()).param("run", execution.runId())
                .update();
        db.sql("update reconciliation_schedule set next_run_at=:next,retry_at=:retry where card_id=:card")
                .param("next", timestamp(next)).param("retry", timestamp(retry)).param("card", target.card()).update();
    }

    List<Execution> history(Target target) {
        return db.sql("""
                select e.* from reconciliation_execution e join reconciliation_schedule s on s.card_id=e.card_id
                where s.owner_id=:owner and s.card_id=:card
                order by e.finished_at desc,e.scheduled_at desc,e.attempt desc limit 25
                """).param("owner", target.owner()).param("card", target.card()).query((rs, index) -> new Execution(
                        instant(rs, "scheduled_at"), rs.getInt("attempt"), instant(rs, "finished_at"),
                        rs.getObject("cycle_start", LocalDate.class), rs.getObject("cycle_end_exclusive", LocalDate.class),
                        rs.getObject("as_of", LocalDate.class), Status.valueOf(rs.getString("status")),
                        rs.getString("error_code"), rs.getObject("run_id", UUID.class))).list();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var time = rs.getObject(column, OffsetDateTime.class);
        return time == null ? null : time.toInstant();
    }

    private static OffsetDateTime timestamp(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
