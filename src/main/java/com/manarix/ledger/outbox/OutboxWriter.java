package com.manarix.ledger.outbox;

import com.manarix.ledger.ledger.infrastructure.FinancialTransactionEntity;
import com.manarix.ledger.shared.api.Correlation;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Component
public class OutboxWriter {

    private static final Logger log = LoggerFactory.getLogger(OutboxWriter.class);

    private final OutboxStore store;
    private final JsonMapper jsonMapper;

    public OutboxWriter(OutboxStore store, JsonMapper jsonMapper) {
        this.store = store;
        this.jsonMapper = jsonMapper;
    }

    public void appendPosted(FinancialTransactionEntity transaction) {
        UUID eventId = UUID.randomUUID();
        String payload = envelope(eventId, transaction);
        store.insert(
                eventId,
                transaction.getId(),
                payload,
                transaction.getPostedAt());
        log.info(
                "outbox queued eventId={} transactionId={} correlationId={}",
                eventId,
                transaction.getId(),
                Correlation.current());
    }

    private String envelope(
            UUID eventId,
            FinancialTransactionEntity transaction) {
        ObjectNode data = jsonMapper.createObjectNode();
        data.put("transactionReference", transaction.getTransactionReference());
        data.put("type", transaction.getTransactionType().name());
        data.put("amount", transaction.getAmount());
        data.put("currency", transaction.getCurrency().name());

        ObjectNode envelope = jsonMapper.createObjectNode();
        envelope.put("eventId", eventId.toString());
        envelope.put("eventType", OutboxStore.EVENT_TYPE);
        envelope.put("schemaVersion", 1);
        envelope.put(
                "occurredAt",
                DateTimeFormatter.ISO_INSTANT.format(transaction.getPostedAt()));
        envelope.put("aggregateType", OutboxStore.AGGREGATE_TYPE);
        envelope.put("aggregateId", transaction.getId().toString());
        envelope.put("correlationId", Correlation.current());
        envelope.set("data", data);
        return jsonMapper.writeValueAsString(envelope);
    }

    public UUID eventId(String payload) {
        JsonNode node = jsonMapper.readTree(payload);
        JsonNode eventId = node.get("eventId");
        if (eventId == null || eventId.asText().isBlank()) {
            throw new IllegalArgumentException("Outbox payload has no eventId");
        }
        return UUID.fromString(eventId.asText());
    }
}
