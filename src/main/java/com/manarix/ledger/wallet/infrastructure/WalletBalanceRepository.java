package com.manarix.ledger.wallet.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WalletBalanceRepository
        extends JpaRepository<WalletBalanceEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from WalletBalanceEntity b where b.walletId = :walletId")
    Optional<WalletBalanceEntity> lockByWalletId(
            @Param("walletId") UUID walletId);
}
