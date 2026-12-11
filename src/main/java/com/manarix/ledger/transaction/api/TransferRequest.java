package com.manarix.ledger.transaction.api;

import com.manarix.ledger.shared.domain.Currency;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;

public record TransferRequest(
        @NotNull UUID sourceWalletId,
        @NotNull UUID destinationWalletId,
        @Positive long amount,
        @NotNull Currency currency) {
}
