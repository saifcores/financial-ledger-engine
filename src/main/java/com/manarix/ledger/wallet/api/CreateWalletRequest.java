package com.manarix.ledger.wallet.api;

import com.manarix.ledger.shared.domain.Currency;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateWalletRequest(
        @NotBlank @Size(max = 128) String customerReference,
        @NotNull Currency currency) {
}
