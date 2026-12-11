package com.manarix.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

class LedgerSimulationTest extends LedgerIntegrationTest {

    @Test
    void sim01NominalTransferBalancesTheJournalAndMovesBothWallets()
            throws Exception {
        UUID walletA = createWallet("sim01-a");
        UUID walletB = createWallet("sim01-b");
        credit(walletA, 100_000, "sim01-credit-a");
        credit(walletB, 50_000, "sim01-credit-b");

        JsonNode transfer = read(mockMvc.perform(post("/api/v1/transactions/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "sim01-transfer")
                        .content(transferBody(walletA, walletB, 25_000)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("TRANSFER"))
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.amount").value(25_000))
                .andExpect(jsonPath("$.currency").value("XOF"))
                .andReturn()
                .getResponse()
                .getContentAsString());

        assertBalance(walletA, 75_000);
        assertBalance(walletB, 75_000);
        assertJournalBalanced(uuid(transfer, "transactionId"));
        Long clearingDebits = jdbc.queryForObject(
                """
                SELECT COALESCE(SUM(e.amount), 0)
                FROM ledger_entries e
                JOIN financial_transactions t ON t.id = e.transaction_id
                WHERE e.account_id = '00000000-0000-0000-0000-000000000001'
                  AND e.entry_side = 'DEBIT'
                  AND t.transaction_type = 'CREDIT'
                  AND t.destination_reference IN (
                      SELECT wallet_reference FROM wallets
                      WHERE id IN (?, ?))
                """,
                Long.class,
                walletA,
                walletB);
        assertThat(clearingDebits).isEqualTo(150_000L);
    }

    @Test
    void sim02IdenticalRetriesPostASingleTransfer() throws Exception {
        UUID walletA = createWallet("sim02-a");
        UUID walletB = createWallet("sim02-b");
        credit(walletA, 100_000, "sim02-credit");
        String body = transferBody(walletA, walletB, 10_000);
        JsonNode first = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            MvcResult result = mockMvc.perform(post("/api/v1/transactions/transfers")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header("Idempotency-Key", "sim02-transfer")
                            .header("X-Correlation-Id", "corr-" + attempt)
                            .content(body))
                    .andExpect(status().isCreated())
                    .andReturn();
            JsonNode json = read(result.getResponse().getContentAsString());
            if (first == null) {
                first = json;
            }
            assertThat(json).isEqualTo(first);
        }
        UUID transactionId = uuid(first, "transactionId");
        Integer postings = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM financial_transactions
                WHERE id = ? AND transaction_type = 'TRANSFER'
                """,
                Integer.class,
                transactionId);
        assertThat(postings).isEqualTo(1);
        assertBalance(walletA, 90_000);
        assertBalance(walletB, 10_000);
    }

    @Test
    void sim03AReusedKeyWithAnotherAmountDoesNotPost() throws Exception {
        UUID walletA = createWallet("sim03-a");
        UUID walletB = createWallet("sim03-b");
        credit(walletA, 100_000, "sim03-credit");
        mockMvc.perform(post("/api/v1/transactions/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "sim03-transfer")
                        .content(transferBody(walletA, walletB, 1_000)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/transactions/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "sim03-transfer")
                        .content(transferBody(walletA, walletB, 2_000)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));

        assertBalance(walletA, 99_000);
        assertBalance(walletB, 1_000);
        Integer transfers = jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transactions WHERE transaction_type = 'TRANSFER' AND source_reference LIKE 'WLT-%' AND amount IN (1000, 2000) AND source_reference = (SELECT wallet_reference FROM wallets WHERE id = ?)",
                Integer.class,
                walletA);
        assertThat(transfers).isEqualTo(1);
    }

    @Test
    void sim04InsufficientFundsPostsNothing() throws Exception {
        UUID walletA = createWallet("sim04-a");
        UUID walletB = createWallet("sim04-b");
        credit(walletA, 10_000, "sim04-credit");

        mockMvc.perform(post("/api/v1/transactions/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "sim04-transfer")
                        .content(transferBody(walletA, walletB, 15_000)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));

        assertBalance(walletA, 10_000);
        assertBalance(walletB, 0);
        Integer transfers = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM financial_transactions
                WHERE transaction_type = 'TRANSFER'
                  AND source_reference = (
                      SELECT wallet_reference FROM wallets WHERE id = ?)
                """,
                Integer.class,
                walletA);
        assertThat(transfers).isZero();

        mockMvc.perform(post("/api/v1/transactions/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "sim04-transfer")
                        .content(transferBody(walletA, walletB, 15_000)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
    }

    @Test
    void sim05ConcurrentDebitsCannotOverdrawTheWallet() throws Exception {
        UUID walletA = createWallet("sim05-a");
        credit(walletA, 100_000, "sim05-credit");
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = pool.submit(() -> debitStatus(walletA, 70_000, "sim05-d1", start));
            Future<Integer> second = pool.submit(() -> debitStatus(walletA, 60_000, "sim05-d2", start));
            start.countDown();
            int statusA = first.get();
            int statusB = second.get();
            assertThat(statusA + statusB).isEqualTo(201 + 409);
            long balance = balanceOf(walletA);
            assertThat(balance).isIn(30_000L, 40_000L);
            assertThat(balance).isNotNegative();
            Integer debits = jdbc.queryForObject(
                    """
                    SELECT COUNT(*) FROM financial_transactions
                    WHERE transaction_type = 'DEBIT'
                      AND source_reference = (
                          SELECT wallet_reference FROM wallets WHERE id = ?)
                    """,
                    Integer.class,
                    walletA);
            assertThat(debits).isEqualTo(1);
            Integer partials = jdbc.queryForObject(
                    """
                    SELECT COUNT(*) FROM financial_transactions t
                    WHERE t.transaction_type = 'DEBIT'
                      AND t.source_reference = (
                          SELECT wallet_reference FROM wallets WHERE id = ?)
                      AND (
                          SELECT COUNT(*) FROM ledger_entries e
                          WHERE e.transaction_id = t.id
                      ) <> 2
                    """,
                    Integer.class,
                    walletA);
            assertThat(partials).isZero();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void sim06ReversalRestoresBalancesAndLeavesTheOriginalJournal()
            throws Exception {
        UUID walletA = createWallet("sim06-a");
        UUID walletB = createWallet("sim06-b");
        credit(walletA, 100_000, "sim06-credit-a");
        credit(walletB, 50_000, "sim06-credit-b");
        JsonNode transfer = read(mockMvc.perform(post("/api/v1/transactions/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "sim06-transfer")
                        .content(transferBody(walletA, walletB, 20_000)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString());
        String transactionId = uuid(transfer, "transactionId").toString();
        String originalEntries = mockMvc.perform(
                        get("/api/v1/transactions/" + transactionId + "/entries"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        mockMvc.perform(post("/api/v1/transactions/" + transactionId + "/reversals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "sim06-reversal")
                        .content("{\"reason\":\"customer request\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("REVERSAL"))
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.amount").value(20_000));

        assertBalance(walletA, 100_000);
        assertBalance(walletB, 50_000);
        String entriesAfter = mockMvc.perform(
                        get("/api/v1/transactions/" + transactionId + "/entries"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(entriesAfter).isEqualTo(originalEntries);
        assertJournalBalanced(UUID.fromString(transactionId));

        mockMvc.perform(post("/api/v1/transactions/" + transactionId + "/reversals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "sim06-reversal-again")
                        .content("{\"reason\":\"second attempt\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_REVERSED"));
        assertBalance(walletA, 100_000);
        assertBalance(walletB, 50_000);
    }

    @Test
    void referenceScenarioConservesTheWalletLiabilityTotal() throws Exception {
        UUID walletA = createWallet("demo-a");
        UUID walletB = createWallet("demo-b");
        credit(walletA, 100_000, "demo-credit-a");
        credit(walletB, 50_000, "demo-credit-b");
        JsonNode first = read(mockMvc.perform(post("/api/v1/transactions/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "demo-transfer-1")
                        .content(transferBody(walletA, walletB, 25_000)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString());
        mockMvc.perform(post("/api/v1/transactions/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "demo-transfer-2")
                        .content(transferBody(walletA, walletB, 10_000)))
                .andExpect(status().isCreated());
        assertBalance(walletA, 65_000);
        assertBalance(walletB, 85_000);

        mockMvc.perform(post("/api/v1/transactions/"
                        + uuid(first, "transactionId") + "/reversals")
                        .header("Idempotency-Key", "demo-reversal"))
                .andExpect(status().isCreated());

        assertBalance(walletA, 90_000);
        assertBalance(walletB, 60_000);
        assertThat(balanceOf(walletA) + balanceOf(walletB)).isEqualTo(150_000);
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

    private void credit(UUID walletId, long amount, String key) throws Exception {
        mockMvc.perform(post("/api/v1/transactions/credits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", key)
                        .content("""
                                {"walletId":"%s","amount":%d,"currency":"XOF"}
                                """.formatted(walletId, amount)))
                .andExpect(status().isCreated());
    }

    private int debitStatus(
            UUID walletId,
            long amount,
            String key,
            CountDownLatch start) throws Exception {
        start.await();
        return mockMvc.perform(post("/api/v1/transactions/debits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", key)
                        .content("""
                                {"walletId":"%s","amount":%d,"currency":"XOF"}
                                """.formatted(walletId, amount)))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private static String transferBody(UUID source, UUID destination, long amount) {
        return """
                {"sourceWalletId":"%s","destinationWalletId":"%s","amount":%d,"currency":"XOF"}
                """.formatted(source, destination, amount);
    }

    private void assertBalance(UUID walletId, long expected) throws Exception {
        mockMvc.perform(get("/api/v1/wallets/" + walletId + "/balance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ledgerBalance").value(expected))
                .andExpect(jsonPath("$.availableBalance").value(expected));
    }

    private long balanceOf(UUID walletId) {
        return jdbc.queryForObject(
                "SELECT ledger_balance FROM wallet_balances WHERE wallet_id = ?",
                Long.class,
                walletId);
    }

    private void assertJournalBalanced(UUID transactionId) {
        Long debits = jdbc.queryForObject(
                """
                SELECT COALESCE(SUM(amount), 0) FROM ledger_entries
                WHERE transaction_id = ? AND entry_side = 'DEBIT'
                """,
                Long.class,
                transactionId);
        Long credits = jdbc.queryForObject(
                """
                SELECT COALESCE(SUM(amount), 0) FROM ledger_entries
                WHERE transaction_id = ? AND entry_side = 'CREDIT'
                """,
                Long.class,
                transactionId);
        assertThat(debits).isEqualTo(credits).isPositive();
    }

}
