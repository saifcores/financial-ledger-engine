package com.manarix.ledger.ledger.infrastructure;

import com.manarix.ledger.ledger.domain.TransactionStatus;
import com.manarix.ledger.ledger.domain.TransactionType;
import com.manarix.ledger.shared.domain.Currency;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "financial_transactions")
public class FinancialTransactionEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 64)
    private String transactionReference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private TransactionType transactionType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TransactionStatus status;

    @Column(nullable = false)
    private long amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private Currency currency;

    @Column(length = 128)
    private String sourceReference;

    @Column(length = 128)
    private String destinationReference;

    private UUID reversalOf;

    @Column(length = 512)
    private String reason;

    @Column(nullable = false, length = 128)
    private String initiatedBy;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant postedAt;

    protected FinancialTransactionEntity() {
    }

    public FinancialTransactionEntity(
            UUID id,
            String transactionReference,
            TransactionType transactionType,
            long amount,
            Currency currency,
            String sourceReference,
            String destinationReference,
            UUID reversalOf,
            String reason,
            String initiatedBy,
            Instant postedAt) {
        this.id = id;
        this.transactionReference = transactionReference;
        this.transactionType = transactionType;
        this.status = TransactionStatus.POSTED;
        this.amount = amount;
        this.currency = currency;
        this.sourceReference = sourceReference;
        this.destinationReference = destinationReference;
        this.reversalOf = reversalOf;
        this.reason = reason;
        this.initiatedBy = initiatedBy;
        this.createdAt = postedAt;
        this.postedAt = postedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getTransactionReference() {
        return transactionReference;
    }

    public TransactionType getTransactionType() {
        return transactionType;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public long getAmount() {
        return amount;
    }

    public Currency getCurrency() {
        return currency;
    }

    public String getSourceReference() {
        return sourceReference;
    }

    public String getDestinationReference() {
        return destinationReference;
    }

    public UUID getReversalOf() {
        return reversalOf;
    }

    public String getReason() {
        return reason;
    }

    public String getInitiatedBy() {
        return initiatedBy;
    }

    public Instant getPostedAt() {
        return postedAt;
    }
}
