package com.manarix.ledger.transaction.application;

import java.util.UUID;

public record ReversalCommand(
        UUID transactionId,
        String reason,
        String idempotencyKey,
        String initiatedBy,
        String correlationId) {
}
