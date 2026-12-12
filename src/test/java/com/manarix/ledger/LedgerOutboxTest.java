package com.manarix.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

class LedgerOutboxTest extends LedgerIntegrationTest {

    @Test
    void postedCreditQueuesOnePendingEventWithoutPersonalData() throws Exception {
        String customer = "outbox-customer-" + UUID.randomUUID();
        UUID walletId = createWallet(customer);
        JsonNode credit = read(mockMvc.perform(post("/api/v1/transactions/credits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "outbox-credit")
                        .header("X-Correlation-Id", "outbox-correlation")
                        .content("""
                                {"walletId":"%s","amount":1500,"currency":"XOF"}
                                """.formatted(walletId)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString());
        UUID transactionId = uuid(credit, "transactionId");

        mockMvc.perform(post("/api/v1/transactions/credits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "outbox-credit")
                        .header("X-Correlation-Id", "outbox-correlation")
                        .content("""
                                {"walletId":"%s","amount":1500,"currency":"XOF"}
                                """.formatted(walletId)))
                .andExpect(status().isCreated());

        Integer rows = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM outbox_events
                WHERE aggregate_id = ?
                """,
                Integer.class,
                transactionId);
        assertThat(rows).isEqualTo(1);
        String status = jdbc.queryForObject(
                """
                SELECT status FROM outbox_events WHERE aggregate_id = ?
                """,
                String.class,
                transactionId);
        assertThat(status).isEqualTo("PENDING");
        String payload = jdbc.queryForObject(
                """
                SELECT payload::text FROM outbox_events WHERE aggregate_id = ?
                """,
                String.class,
                transactionId);
        JsonNode event = read(payload);
        assertThat(event.get("eventType").asText())
                .isEqualTo("ledger.transaction.posted");
        assertThat(event.get("aggregateId").asText())
                .isEqualTo(transactionId.toString());
        assertThat(event.get("correlationId").asText())
                .isEqualTo("outbox-correlation");
        assertThat(event.get("data").get("type").asText()).isEqualTo("CREDIT");
        assertThat(event.get("data").get("amount").asLong()).isEqualTo(1500L);
        assertThat(event.get("data").get("currency").asText()).isEqualTo("XOF");
        assertThat(payload).doesNotContain(customer);
        assertThat(payload).doesNotContain(walletId.toString());
        assertThat(event.get("data").has("walletId")).isFalse();
        assertThat(event.get("data").has("customerReference")).isFalse();
    }

    @Test
    void rejectedDebitWritesNoOutboxEvent() throws Exception {
        UUID walletId = createWallet("outbox-empty");
        Integer before = jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_events",
                Integer.class);
        mockMvc.perform(post("/api/v1/transactions/debits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "outbox-debit-empty")
                        .content("""
                                {"walletId":"%s","amount":100,"currency":"XOF"}
                                """.formatted(walletId)))
                .andExpect(status().isConflict());
        Integer after = jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_events",
                Integer.class);
        assertThat(after).isEqualTo(before);
        Integer journals = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM financial_transactions t
                WHERE t.destination_reference IN (
                    SELECT wallet_reference FROM wallets WHERE id = ?)
                   OR t.source_reference IN (
                    SELECT wallet_reference FROM wallets WHERE id = ?)
                """,
                Integer.class,
                walletId,
                walletId);
        assertThat(journals).isZero();
    }

    private UUID createWallet(String customer) throws Exception {
        String json = mockMvc.perform(post("/api/v1/wallets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerReference":"%s","currency":"XOF"}
                                """.formatted(customer)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return uuid(read(json), "walletId");
    }
}
