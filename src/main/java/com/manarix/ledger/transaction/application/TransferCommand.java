package com.manarix.ledger.transaction.application;

import com.manarix.ledger.shared.domain.Currency;
import java.util.UUID;

public record TransferCommand(
        UUID sourceWalletId,
        UUID destinationWalletId,
        long amount,
        Currency currency,
        String idempotencyKey,
        String initiatedBy,
        String correlationId) {
}
