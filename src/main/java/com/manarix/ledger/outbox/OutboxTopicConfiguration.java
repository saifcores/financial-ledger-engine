package com.manarix.ledger.outbox;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
@ConditionalOnProperty(
        name = "ledger.outbox.topic-auto-create",
        havingValue = "true")
public class OutboxTopicConfiguration {

    @Bean
    NewTopic ledgerTransactionPostedTopic(OutboxProperties properties) {
        return TopicBuilder.name(properties.getTopic())
                .partitions(1)
                .replicas(1)
                .build();
    }
}
