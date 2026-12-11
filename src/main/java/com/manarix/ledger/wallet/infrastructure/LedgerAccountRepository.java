package com.manarix.ledger.wallet.infrastructure;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerAccountRepository
        extends JpaRepository<LedgerAccountEntity, UUID> {

    Optional<LedgerAccountEntity> findByWalletId(UUID walletId);
}
