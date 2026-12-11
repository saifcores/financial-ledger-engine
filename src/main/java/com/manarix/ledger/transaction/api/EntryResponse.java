package com.manarix.ledger.transaction.api;

import com.manarix.ledger.ledger.infrastructure.LedgerEntryEntity;
import com.manarix.ledger.shared.domain.Currency;
import com.manarix.ledger.shared.domain.EntrySide;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

public record EntryResponse(
        UUID entryId,
        UUID transactionId,
        UUID accountId,
        String accountReference,
        EntrySide entrySide,
        long amount,
        Currency currency,
        String createdAt) {

    public static EntryResponse from(
            LedgerEntryEntity entry,
            String accountReference) {
        return new EntryResponse(
                entry.getId(),
                entry.getTransactionId(),
                entry.getAccountId(),
                accountReference,
                entry.getEntrySide(),
                entry.getAmount(),
                entry.getCurrency(),
                DateTimeFormatter.ISO_INSTANT.format(entry.getCreatedAt()));
    }
}
