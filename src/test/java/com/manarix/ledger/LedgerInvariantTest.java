package com.manarix.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;

class LedgerInvariantTest extends LedgerIntegrationTest {

    @Test
    void postedEntriesCannotBeUpdatedOrDeleted() throws Exception {
        String walletJson = mockMvc.perform(post("/api/v1/wallets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerReference":"immutable","currency":"XOF"}
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID walletId = UUID.fromString(uuid(read(walletJson), "walletId").toString());
        mockMvc.perform(post("/api/v1/transactions/credits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "immutable-credit")
                        .content("""
                                {"walletId":"%s","amount":1000,"currency":"XOF"}
                                """.formatted(walletId)))
                .andExpect(status().isCreated());
        UUID entryId = jdbc.queryForObject(
                """
                SELECT e.id FROM ledger_entries e
                JOIN ledger_accounts a ON a.id = e.account_id
                WHERE a.wallet_id = ?
                """,
                UUID.class,
                walletId);

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE ledger_entries SET amount = 1 WHERE id = ?", entryId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.update(
                "DELETE FROM ledger_entries WHERE id = ?", entryId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("immutable");

        jdbc.execute((Connection connection) -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET ROLE ledger_app");
                try {
                    statement.execute(
                            "UPDATE ledger_entries SET amount = 1 WHERE id = '"
                                    + entryId + "'");
                    throw new AssertionError("ledger_app updated an entry");
                } catch (Exception exception) {
                    assertThat(exception.getMessage().toLowerCase())
                            .containsAnyOf("permission", "immutable");
                } finally {
                    statement.execute("RESET ROLE");
                }
            }
            return null;
        });
    }

    @Test
    void anUnbalancedJournalIsRejectedOnCommit() {
        UUID transactionId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO financial_transactions (
                    id, transaction_reference, transaction_type, status,
                    amount, currency, initiated_by, posted_at)
                VALUES (?, ?, 'CREDIT', 'POSTED', 10, 'XOF', 'test', now())
                """,
                transactionId,
                "TXN-" + transactionId.toString().replace("-", ""));

        assertThatThrownBy(() -> jdbc.execute((Connection connection) -> {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.execute(
                        """
                        INSERT INTO ledger_entries (
                            id, transaction_id, account_id, entry_side,
                            amount, currency)
                        VALUES (
                            '%s', '%s',
                            '00000000-0000-0000-0000-000000000001',
                            'DEBIT', 10, 'XOF')
                        """.formatted(UUID.randomUUID(), transactionId));
                connection.commit();
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
            return null;
        })).hasMessageContaining("unbalanced");
    }

    @Test
    void aCommittedKeyWithoutAResponseIsNotPostedAgain() throws Exception {
        String walletJson = mockMvc.perform(post("/api/v1/wallets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerReference":"in-progress","currency":"XOF"}
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID walletId = UUID.fromString(uuid(read(walletJson), "walletId").toString());
        jdbc.update(
                """
                INSERT INTO idempotency_records (
                    id, scope, idempotency_key, request_hash)
                VALUES (?, 'credit', 'orphan-key', ?)
                """,
                UUID.randomUUID(),
                com.manarix.ledger.idempotency.RequestHasher.credit(
                        walletId, 500, com.manarix.ledger.shared.domain.Currency.XOF));

        mockMvc.perform(post("/api/v1/transactions/credits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "orphan-key")
                        .content("""
                                {"walletId":"%s","amount":500,"currency":"XOF"}
                                """.formatted(walletId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_IN_PROGRESS"));

        Integer credits = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM financial_transactions
                WHERE destination_reference = (
                    SELECT wallet_reference FROM wallets WHERE id = ?)
                """,
                Integer.class,
                walletId);
        assertThat(credits).isZero();
    }
}
