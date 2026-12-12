package com.manarix.ledger.outbox;

import com.manarix.ledger.outbox.OutboxStore.PendingOutbox;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxStore store;
    private final OutboxProperties properties;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;
    private final TransactionTemplate claimTransaction;
    private final TransactionTemplate markTransaction;

    public OutboxPublisher(
            OutboxStore store,
            OutboxProperties properties,
            KafkaTemplate<String, String> kafka,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.store = store;
        this.properties = properties;
        this.kafka = kafka;
        this.clock = clock;
        this.claimTransaction = requiresNew(transactions);
        this.markTransaction = requiresNew(transactions);
    }

    /**
     * Claims due rows, commits the lease, then sends outside that
     * transaction. The row becomes PUBLISHED only after the broker ack.
     */
    public void publishPending() {
        Instant now = clock.instant();
        List<PendingOutbox> claimed = claimTransaction.execute(status -> store.claim(
                now,
                now.plus(properties.getLease()),
                properties.getBatchSize()));
        if (claimed == null || claimed.isEmpty()) {
            return;
        }
        for (PendingOutbox event : claimed) {
            try {
                kafka.send(
                        properties.getTopic(),
                        event.aggregateId().toString(),
                        event.payload())
                        .get(
                                properties.getSendTimeout().toMillis(),
                                TimeUnit.MILLISECONDS);
                markTransaction.executeWithoutResult(status -> store.markPublished(event.id(), clock.instant()));
                log.info(
                        "outbox published eventId={} aggregateId={}",
                        event.id(),
                        event.aggregateId());
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                fail(event, exception);
                break;
            } catch (Exception exception) {
                fail(event, exception);
            }
        }
    }

    private void fail(PendingOutbox event, Exception exception) {
        resetProducer();
        String error = errorMessage(exception);
        markTransaction.executeWithoutResult(status -> store.markFailed(
                event.id(),
                error,
                clock.instant(),
                properties.getMaxRetries(),
                properties.getBackoff(),
                properties.getBackoffCap()));
        log.warn(
                "outbox publish failed eventId={} error={}",
                event.id(),
                error);
    }

    private void resetProducer() {
        try {
            kafka.getProducerFactory().reset();
        } catch (RuntimeException exception) {
            log.debug("Kafka producer reset failed", exception);
        }
    }

    private static TransactionTemplate requiresNew(
            PlatformTransactionManager transactions) {
        TransactionTemplate template = new TransactionTemplate(transactions);
        template.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private static String errorMessage(Exception exception) {
        Throwable root = exception;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        if (message == null || message.isBlank()) {
            message = root.getClass().getSimpleName();
        }
        return message.length() <= 1000
                ? message
                : message.substring(0, 1000);
    }
}
