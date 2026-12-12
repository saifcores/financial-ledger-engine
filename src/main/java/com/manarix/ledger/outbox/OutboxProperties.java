package com.manarix.ledger.outbox;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ledger.outbox")
public class OutboxProperties {

    private String topic = "ledger.transaction.posted";
    private boolean publisherEnabled = true;
    private boolean consumerEnabled = true;
    private boolean topicAutoCreate = true;
    private Duration pollDelay = Duration.ofSeconds(5);
    private Duration lease = Duration.ofSeconds(30);
    private Duration backoff = Duration.ofSeconds(1);
    private Duration backoffCap = Duration.ofSeconds(60);
    private int maxRetries = 5;
    private int batchSize = 20;
    private Duration sendTimeout = Duration.ofSeconds(10);

    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public boolean isPublisherEnabled() {
        return publisherEnabled;
    }

    public void setPublisherEnabled(boolean publisherEnabled) {
        this.publisherEnabled = publisherEnabled;
    }

    public boolean isConsumerEnabled() {
        return consumerEnabled;
    }

    public void setConsumerEnabled(boolean consumerEnabled) {
        this.consumerEnabled = consumerEnabled;
    }

    public boolean isTopicAutoCreate() {
        return topicAutoCreate;
    }

    public void setTopicAutoCreate(boolean topicAutoCreate) {
        this.topicAutoCreate = topicAutoCreate;
    }

    public Duration getPollDelay() {
        return pollDelay;
    }

    public void setPollDelay(Duration pollDelay) {
        this.pollDelay = pollDelay;
    }

    public Duration getLease() {
        return lease;
    }

    public void setLease(Duration lease) {
        this.lease = lease;
    }

    public Duration getBackoff() {
        return backoff;
    }

    public void setBackoff(Duration backoff) {
        this.backoff = backoff;
    }

    public Duration getBackoffCap() {
        return backoffCap;
    }

    public void setBackoffCap(Duration backoffCap) {
        this.backoffCap = backoffCap;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public void setMaxRetries(int maxRetries) {
        this.maxRetries = maxRetries;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public Duration getSendTimeout() {
        return sendTimeout;
    }

    public void setSendTimeout(Duration sendTimeout) {
        this.sendTimeout = sendTimeout;
    }
}
