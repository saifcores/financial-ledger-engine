package com.manarix.ledger.transaction.api;

import com.manarix.ledger.shared.domain.Currency;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;

public record WalletAmountRequest(
        @NotNull UUID walletId,
        @Positive long amount,
        @NotNull Currency currency) {
}
