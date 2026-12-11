package com.manarix.ledger.transaction.application;

import com.manarix.ledger.shared.domain.Currency;
import java.util.UUID;

public record CreditCommand(
        UUID walletId,
        long amount,
        Currency currency,
        String idempotencyKey,
        String initiatedBy,
        String correlationId) {
}
