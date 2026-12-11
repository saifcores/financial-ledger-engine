package com.manarix.ledger.wallet.application;

import com.manarix.ledger.shared.application.BusinessRejection;
import com.manarix.ledger.shared.application.ErrorCodes;
import com.manarix.ledger.shared.domain.AccountType;
import com.manarix.ledger.shared.domain.Currency;
import com.manarix.ledger.shared.domain.NormalBalance;
import com.manarix.ledger.wallet.api.WalletResponse;
import com.manarix.ledger.wallet.domain.WalletStatus;
import com.manarix.ledger.wallet.infrastructure.LedgerAccountEntity;
import com.manarix.ledger.wallet.infrastructure.LedgerAccountRepository;
import com.manarix.ledger.wallet.infrastructure.WalletBalanceEntity;
import com.manarix.ledger.wallet.infrastructure.WalletBalanceRepository;
import com.manarix.ledger.wallet.infrastructure.WalletEntity;
import com.manarix.ledger.wallet.infrastructure.WalletRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WalletService {

    private final WalletRepository wallets;
    private final LedgerAccountRepository accounts;
    private final WalletBalanceRepository balances;
    private final Clock clock;

    public WalletService(
            WalletRepository wallets,
            LedgerAccountRepository accounts,
            WalletBalanceRepository balances,
            Clock clock) {
        this.wallets = wallets;
        this.accounts = accounts;
        this.balances = balances;
        this.clock = clock;
    }

    @Transactional
    public WalletResponse create(String customerReference, Currency currency) {
        if (customerReference == null || customerReference.isBlank()
                || customerReference.length() > 128) {
            throw new BusinessRejection(
                    400,
                    ErrorCodes.VALIDATION_ERROR,
                    "Validation failed",
                    "customerReference is required and limited to 128 characters.");
        }
        if (currency != Currency.XOF) {
            throw new BusinessRejection(
                    422,
                    ErrorCodes.CURRENCY_MISMATCH,
                    "Currency mismatch",
                    "Only XOF is supported.");
        }
        UUID walletId = UUID.randomUUID();
        Instant now = clock.instant();
        WalletEntity wallet = wallets.save(new WalletEntity(
                walletId,
                "WLT-" + walletId.toString().replace("-", ""),
                customerReference.trim(),
                currency,
                WalletStatus.ACTIVE,
                now));
        accounts.save(new LedgerAccountEntity(
                UUID.randomUUID(),
                "LIA-" + walletId,
                AccountType.WALLET_LIABILITY,
                NormalBalance.CREDIT,
                walletId,
                currency,
                "ACTIVE",
                now));
        balances.save(new WalletBalanceEntity(walletId, 0, 0, 0, now));
        return WalletResponse.from(wallet);
    }
}
