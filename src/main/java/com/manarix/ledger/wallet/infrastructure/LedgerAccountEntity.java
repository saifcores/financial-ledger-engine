package com.manarix.ledger.wallet.infrastructure;

import com.manarix.ledger.shared.domain.AccountType;
import com.manarix.ledger.shared.domain.Currency;
import com.manarix.ledger.shared.domain.NormalBalance;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_accounts")
public class LedgerAccountEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 64)
    private String accountReference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private AccountType accountType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 6)
    private NormalBalance normalBalance;

    private UUID walletId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private Currency currency;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(nullable = false)
    private Instant createdAt;

    protected LedgerAccountEntity() {
    }

    public LedgerAccountEntity(
            UUID id,
            String accountReference,
            AccountType accountType,
            NormalBalance normalBalance,
            UUID walletId,
            Currency currency,
            String status,
            Instant createdAt) {
        this.id = id;
        this.accountReference = accountReference;
        this.accountType = accountType;
        this.normalBalance = normalBalance;
        this.walletId = walletId;
        this.currency = currency;
        this.status = status;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getAccountReference() {
        return accountReference;
    }

    public AccountType getAccountType() {
        return accountType;
    }

    public NormalBalance getNormalBalance() {
        return normalBalance;
    }

    public UUID getWalletId() {
        return walletId;
    }

    public Currency getCurrency() {
        return currency;
    }

    public String getStatus() {
        return status;
    }
}
