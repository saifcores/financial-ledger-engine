package com.manarix.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.manarix.ledger.outbox.OutboxConsumer;
import com.manarix.ledger.outbox.OutboxProperties;
import com.manarix.ledger.outbox.OutboxPublisher;
import com.github.dockerjava.api.DockerClient;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
class LedgerOutboxKafkaTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.1");

    static {
        POSTGRES.start();
        KAFKA.start();
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("ledger.outbox.publisher-enabled", () -> "false");
        registry.add("ledger.outbox.consumer-enabled", () -> "true");
        registry.add("ledger.outbox.topic-auto-create", () -> "true");
        registry.add("ledger.outbox.backoff", () -> "0s");
        registry.add("ledger.outbox.max-retries", () -> "20");
        registry.add("ledger.outbox.send-timeout", () -> "8s");
        registry.add("spring.kafka.producer.properties.max.block.ms", () -> "3000");
        registry.add(
                "spring.kafka.producer.properties.request.timeout.ms",
                () -> "3000");
        registry.add(
                "spring.kafka.producer.properties.delivery.timeout.ms",
                () -> "5000");
        registry.add("spring.kafka.producer.properties.linger.ms", () -> "0");
        registry.add(
                "spring.kafka.producer.properties.metadata.max.age.ms",
                () -> "500");
        registry.add(
                "spring.kafka.producer.properties.reconnect.backoff.ms",
                () -> "200");
        registry.add(
                "spring.kafka.producer.properties.reconnect.backoff.max.ms",
                () -> "1000");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private OutboxPublisher publisher;

    @Autowired
    private OutboxConsumer consumer;

    @Autowired
    private OutboxProperties properties;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Test
    void sim07StoppedBrokerKeepsTheJournalAndPublishesOnceAfterRecovery()
            throws Exception {
        UUID walletA = createWallet("sim07-a");
        UUID walletB = createWallet("sim07-b");
        credit(walletA, 100_000, "sim07-credit-a");
        credit(walletB, 50_000, "sim07-credit-b");
        awaitDrained();
        awaitDeliveries(2);

        pauseKafka();
        try {
            JsonNode transfer = postTransfer(walletA, walletB);
            UUID transactionId = uuid(transfer, "transactionId");
            UUID eventId = eventId(transactionId);
            Integer journals = journalCount();
            publisher.publishPending();

            assertThat(journalCount()).isEqualTo(journals);
            assertThat(statusOf(transactionId)).isEqualTo("PENDING");
            assertThat(retryCount(transactionId)).isGreaterThanOrEqualTo(1);
            assertThat(inboxFor(eventId)).isZero();

            resumeKafka();
            kafka.getProducerFactory().reset();
            awaitPublished(transactionId);
            awaitInbox(eventId);
            awaitDeliveries(3);
            assertThat(journalCount()).isEqualTo(journals);
            assertThat(statusOf(transactionId)).isEqualTo("PUBLISHED");
            assertThat(inboxFor(eventId)).isEqualTo(1);

            long deliveries = consumer.deliveryCount();
            kafka.send(
                    properties.getTopic(),
                    transactionId.toString(),
                    payloadOf(transactionId))
                    .get(10, TimeUnit.SECONDS);
            awaitDeliveries(deliveries + 1);
            assertThat(inboxFor(eventId)).isEqualTo(1);
            assertThat(journalCount()).isEqualTo(journals);
        } finally {
            resumeKafka();
        }
    }

    private static void pauseKafka() {
        docker().pauseContainerCmd(KAFKA.getContainerId()).exec();
    }

    private static void resumeKafka() {
        try {
            docker().unpauseContainerCmd(KAFKA.getContainerId()).exec();
        } catch (RuntimeException exception) {
            if (exception.getMessage() == null
                    || !exception.getMessage().toLowerCase().contains("is not paused")) {
                throw exception;
            }
        }
    }

    private static DockerClient docker() {
        return KAFKA.getDockerClient();
    }

    private void awaitDrained() throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(40).toNanos();
        while (System.nanoTime() < deadline) {
            publisher.publishPending();
            Integer pending = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM outbox_events WHERE status = 'PENDING'",
                    Integer.class);
            if (pending != null && pending == 0) {
                return;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("outbox was not drained");
    }

    private void awaitPublished(UUID transactionId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(40).toNanos();
        while (System.nanoTime() < deadline) {
            publisher.publishPending();
            if ("PUBLISHED".equals(statusOf(transactionId))) {
                return;
            }
            Thread.sleep(300);
        }
        throw new AssertionError("event stayed " + statusOf(transactionId));
    }

    private void awaitInbox(UUID eventId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(40).toNanos();
        while (System.nanoTime() < deadline) {
            if (inboxFor(eventId) == 1) {
                return;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("inbox missing " + eventId);
    }

    private void awaitDeliveries(long expected) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(40).toNanos();
        while (System.nanoTime() < deadline) {
            if (consumer.deliveryCount() >= expected) {
                return;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("deliveries " + consumer.deliveryCount());
    }

    private JsonNode postTransfer(UUID source, UUID destination) throws Exception {
        String body = mockMvc.perform(post("/api/v1/transactions/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "sim07-transfer")
                .content("""
                        {"sourceWalletId":"%s","destinationWalletId":"%s","amount":25000,"currency":"XOF"}
                        """.formatted(source, destination)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return jsonMapper.readTree(body);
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
        return uuid(jsonMapper.readTree(json), "walletId");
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

    private Integer journalCount() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transactions",
                Integer.class);
    }

    private Integer inboxFor(UUID eventId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM inbox_events WHERE event_id = ?",
                Integer.class,
                eventId);
    }

    private UUID eventId(UUID transactionId) {
        String payload = payloadOf(transactionId);
        return UUID.fromString(
                jsonMapper.readTree(payload).get("eventId").asText());
    }

    private String statusOf(UUID transactionId) {
        return jdbc.queryForObject(
                """
                        SELECT status FROM outbox_events WHERE aggregate_id = ?
                        """,
                String.class,
                transactionId);
    }

    private Integer retryCount(UUID transactionId) {
        return jdbc.queryForObject(
                """
                        SELECT retry_count FROM outbox_events WHERE aggregate_id = ?
                        """,
                Integer.class,
                transactionId);
    }

    private String payloadOf(UUID transactionId) {
        return jdbc.queryForObject(
                """
                        SELECT payload::text FROM outbox_events WHERE aggregate_id = ?
                        """,
                String.class,
                transactionId);
    }

    private static UUID uuid(JsonNode node, String field) {
        return UUID.fromString(node.get(field).asText());
    }
}
