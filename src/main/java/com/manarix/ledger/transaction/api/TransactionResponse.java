package com.manarix.ledger.transaction.api;

import com.manarix.ledger.ledger.infrastructure.FinancialTransactionEntity;
import com.manarix.ledger.shared.domain.Currency;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

public record TransactionResponse(
        UUID transactionId,
        String reference,
        String type,
        String status,
        long amount,
        Currency currency,
        String postedAt) {

    public static TransactionResponse from(FinancialTransactionEntity transaction) {
        return new TransactionResponse(
                transaction.getId(),
                transaction.getTransactionReference(),
                transaction.getTransactionType().name(),
                transaction.getStatus().name(),
                transaction.getAmount(),
                transaction.getCurrency(),
                DateTimeFormatter.ISO_INSTANT.format(transaction.getPostedAt()));
    }
}
