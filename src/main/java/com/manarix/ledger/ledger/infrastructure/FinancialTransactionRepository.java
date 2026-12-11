package com.manarix.ledger.ledger.infrastructure;

import com.manarix.ledger.ledger.domain.TransactionStatus;
import com.manarix.ledger.ledger.domain.TransactionType;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FinancialTransactionRepository
        extends JpaRepository<FinancialTransactionEntity, UUID> {

    boolean existsByReversalOfAndTransactionTypeAndStatus(
            UUID reversalOf,
            TransactionType transactionType,
            TransactionStatus status);
}
