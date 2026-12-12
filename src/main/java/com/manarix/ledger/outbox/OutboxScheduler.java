package com.manarix.ledger.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

@Configuration
@EnableScheduling
@ConditionalOnProperty(
        name = "ledger.outbox.publisher-enabled",
        havingValue = "true")
public class OutboxScheduler implements SchedulingConfigurer {

    private final OutboxPublisher publisher;
    private final OutboxProperties properties;

    public OutboxScheduler(
            OutboxPublisher publisher,
            OutboxProperties properties) {
        this.publisher = publisher;
        this.properties = properties;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(
                publisher::publishPending,
                properties.getPollDelay());
    }
}
