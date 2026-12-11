package com.manarix.ledger.wallet.api;

import java.util.UUID;
import com.manarix.ledger.shared.domain.Currency;

public record BalanceResponse(
        UUID walletId,
        Currency currency,
        long ledgerBalance,
        long availableBalance) {
}
