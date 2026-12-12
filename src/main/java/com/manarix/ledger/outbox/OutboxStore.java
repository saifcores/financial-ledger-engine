package com.manarix.ledger.outbox;

import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class OutboxStore {

    static final String EVENT_TYPE = "ledger.transaction.posted";
    static final String AGGREGATE_TYPE = "FinancialTransaction";
    static final String CONSUMER_NAME = "ledger-demo";

    private final JdbcTemplate jdbc;

    public OutboxStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(
            UUID eventId,
            UUID aggregateId,
            String payload,
            Instant occurredAt) {
        int inserted = jdbc.update(
                """
                INSERT INTO outbox_events (
                    id, aggregate_type, aggregate_id, event_type,
                    schema_version, payload, status, retry_count,
                    next_attempt_at, created_at)
                VALUES (?, ?, ?, ?, 1, ?, 'PENDING', 0, ?, ?)
                """,
                eventId,
                AGGREGATE_TYPE,
                aggregateId,
                EVENT_TYPE,
                jsonb(payload),
                utc(occurredAt),
                utc(occurredAt));
        if (inserted != 1) {
            throw new IllegalStateException(
                    "Outbox event was not inserted: " + eventId);
        }
    }

    public List<PendingOutbox> claim(
            Instant now,
            Instant leasedUntil,
            int batchSize) {
        List<PendingOutbox> due = jdbc.query(
                """
                SELECT id, aggregate_id, payload
                FROM outbox_events
                WHERE status = 'PENDING'
                  AND next_attempt_at <= ?
                ORDER BY created_at, id
                LIMIT ?
                FOR UPDATE SKIP LOCKED
                """,
                (rs, rowNum) -> new PendingOutbox(
                        rs.getObject("id", UUID.class),
                        rs.getObject("aggregate_id", UUID.class),
                        jsonText(rs.getObject("payload"))),
                utc(now),
                batchSize);
        for (PendingOutbox event : due) {
            jdbc.update(
                    """
                    UPDATE outbox_events
                    SET next_attempt_at = ?
                    WHERE id = ? AND status = 'PENDING'
                    """,
                    utc(leasedUntil),
                    event.id());
        }
        return due;
    }

    public void markPublished(UUID eventId, Instant publishedAt) {
        jdbc.update(
                """
                UPDATE outbox_events
                SET status = 'PUBLISHED', published_at = ?
                WHERE id = ? AND status = 'PENDING'
                """,
                utc(publishedAt),
                eventId);
    }

    public void markFailed(
            UUID eventId,
            String error,
            Instant now,
            int maxRetries,
            Duration backoff,
            Duration backoffCap) {
        Integer current = jdbc.queryForObject(
                """
                SELECT retry_count FROM outbox_events
                WHERE id = ? FOR UPDATE
                """,
                Integer.class,
                eventId);
        if (current == null) {
            return;
        }
        int nextRetry = current + 1;
        boolean dead = nextRetry >= maxRetries;
        Instant nextAttempt = dead
                ? now
                : now.plus(delay(nextRetry, backoff, backoffCap));
        jdbc.update(
                """
                UPDATE outbox_events
                SET retry_count = ?,
                    status = ?,
                    last_error = ?,
                    next_attempt_at = ?
                WHERE id = ? AND status = 'PENDING'
                """,
                nextRetry,
                dead ? "DEAD" : "PENDING",
                error,
                utc(nextAttempt),
                eventId);
    }

    @Transactional
    public void recordInbox(UUID eventId, Instant processedAt) {
        jdbc.update(
                """
                INSERT INTO inbox_events (event_id, consumer_name, processed_at)
                VALUES (?, ?, ?)
                ON CONFLICT (event_id) DO NOTHING
                """,
                eventId,
                CONSUMER_NAME,
                utc(processedAt));
    }

    private static Duration delay(
            int retryCount,
            Duration backoff,
            Duration backoffCap) {
        int exponent = Math.min(Math.max(retryCount - 1, 0), 6);
        Duration delay = backoff.multipliedBy(1L << exponent);
        return delay.compareTo(backoffCap) > 0 ? backoffCap : delay;
    }

    private static PGobject jsonb(String value) {
        PGobject json = new PGobject();
        try {
            json.setType("jsonb");
            json.setValue(value);
        } catch (SQLException exception) {
            throw new IllegalStateException(exception);
        }
        return json;
    }

    private static String jsonText(Object value) {
        if (value instanceof PGobject pg) {
            return pg.getValue();
        }
        return value == null ? null : value.toString();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    public record PendingOutbox(UUID id, UUID aggregateId, String payload) {
    }
}
