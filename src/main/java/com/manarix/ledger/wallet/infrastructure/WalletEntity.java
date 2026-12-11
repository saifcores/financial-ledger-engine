package com.manarix.ledger.wallet.infrastructure;

import com.manarix.ledger.shared.domain.Currency;
import com.manarix.ledger.wallet.domain.WalletStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallets")
public class WalletEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 64)
    private String walletReference;

    @Column(nullable = false, length = 128)
    private String customerReference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private Currency currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private WalletStatus status;

    @Column(nullable = false)
    private Instant createdAt;

    protected WalletEntity() {
    }

    public WalletEntity(
            UUID id,
            String walletReference,
            String customerReference,
            Currency currency,
            WalletStatus status,
            Instant createdAt) {
        this.id = id;
        this.walletReference = walletReference;
        this.customerReference = customerReference;
        this.currency = currency;
        this.status = status;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getWalletReference() {
        return walletReference;
    }

    public String getCustomerReference() {
        return customerReference;
    }

    public Currency getCurrency() {
        return currency;
    }

    public WalletStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
