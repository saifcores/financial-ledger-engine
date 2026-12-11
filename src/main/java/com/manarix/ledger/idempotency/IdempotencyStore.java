package com.manarix.ledger.idempotency;

import java.util.Optional;
import java.util.UUID;
import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class IdempotencyStore {

    private final JdbcTemplate jdbc;

    public IdempotencyStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UUID> tryInsert(String scope, String key, String hash) {
        UUID id = UUID.randomUUID();
        int inserted = jdbc.update(
                """
                INSERT INTO idempotency_records
                    (id, scope, idempotency_key, request_hash)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (scope, idempotency_key) DO NOTHING
                """,
                id,
                scope,
                key,
                hash);
        return inserted == 1 ? Optional.of(id) : Optional.empty();
    }

    public IdempotencyRow load(String scope, String key) {
        return jdbc.queryForObject(
                """
                SELECT request_hash, response_status, response_body
                FROM idempotency_records
                WHERE scope = ? AND idempotency_key = ?
                """,
                (rs, rowNum) -> new IdempotencyRow(
                        rs.getString("request_hash"),
                        rs.getObject("response_status", Integer.class),
                        jsonText(rs.getObject("response_body"))),
                scope,
                key);
    }

    public void complete(
            UUID id,
            UUID transactionId,
            int status,
            String body) {
        PGobject json = new PGobject();
        try {
            json.setType("jsonb");
            json.setValue(body);
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException(exception);
        }
        int updated = jdbc.update(
                """
                UPDATE idempotency_records
                SET transaction_id = ?, response_status = ?, response_body = ?
                WHERE id = ?
                """,
                transactionId,
                status,
                json,
                id);
        if (updated != 1) {
            throw new IllegalStateException(
                    "Idempotency record was not completed: " + id);
        }
    }

    private static String jsonText(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof PGobject pg) {
            return pg.getValue();
        }
        return value.toString();
    }

    public record IdempotencyRow(
            String requestHash,
            Integer responseStatus,
            String responseBody) {
    }
}
