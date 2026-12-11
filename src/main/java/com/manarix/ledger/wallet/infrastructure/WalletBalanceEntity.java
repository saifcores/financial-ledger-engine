package com.manarix.ledger.wallet.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallet_balances")
public class WalletBalanceEntity {

    @Id
    private UUID walletId;

    @Column(nullable = false)
    private long ledgerBalance;

    @Column(nullable = false)
    private long availableBalance;

    @Column(nullable = false)
    private long version;

    @Column(nullable = false)
    private Instant updatedAt;

    protected WalletBalanceEntity() {
    }

    public WalletBalanceEntity(
            UUID walletId,
            long ledgerBalance,
            long availableBalance,
            long version,
            Instant updatedAt) {
        this.walletId = walletId;
        this.ledgerBalance = ledgerBalance;
        this.availableBalance = availableBalance;
        this.version = version;
        this.updatedAt = updatedAt;
    }

    public UUID getWalletId() {
        return walletId;
    }

    public long getLedgerBalance() {
        return ledgerBalance;
    }

    public long getAvailableBalance() {
        return availableBalance;
    }

    public long getVersion() {
        return version;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void apply(long delta, Instant updatedAt) {
        this.ledgerBalance = Math.addExact(this.ledgerBalance, delta);
        this.availableBalance = Math.addExact(this.availableBalance, delta);
        this.version = Math.addExact(this.version, 1);
        this.updatedAt = updatedAt;
    }
}
