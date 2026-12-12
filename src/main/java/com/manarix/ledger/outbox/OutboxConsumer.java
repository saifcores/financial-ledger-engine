package com.manarix.ledger.outbox;

import java.time.Clock;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        name = "ledger.outbox.consumer-enabled",
        havingValue = "true")
public class OutboxConsumer {

    private final OutboxStore store;
    private final OutboxWriter writer;
    private final Clock clock;
    private final AtomicLong deliveries = new AtomicLong();

    public OutboxConsumer(
            OutboxStore store,
            OutboxWriter writer,
            Clock clock) {
        this.store = store;
        this.writer = writer;
        this.clock = clock;
    }

    @KafkaListener(
            topics = "${ledger.outbox.topic}",
            groupId = "ledger-demo")
    public void onPosted(String payload) {
        store.recordInbox(writer.eventId(payload), clock.instant());
        deliveries.incrementAndGet();
    }

    public long deliveryCount() {
        return deliveries.get();
    }
}
