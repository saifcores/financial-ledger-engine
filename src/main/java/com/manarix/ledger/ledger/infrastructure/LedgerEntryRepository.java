package com.manarix.ledger.ledger.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerEntryRepository
        extends JpaRepository<LedgerEntryEntity, UUID> {

    List<LedgerEntryEntity> findByTransactionIdOrderByCreatedAtAscIdAsc(
            UUID transactionId);

    List<LedgerEntryEntity> findByAccountIdOrderByCreatedAtAscIdAsc(
            UUID accountId);
}
