package com.manarix.ledger.wallet.api;

import com.manarix.ledger.shared.domain.Currency;
import com.manarix.ledger.wallet.domain.WalletStatus;
import com.manarix.ledger.wallet.infrastructure.WalletEntity;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

public record WalletResponse(
        UUID walletId,
        String walletReference,
        String customerReference,
        Currency currency,
        WalletStatus status,
        String createdAt) {

    public static WalletResponse from(WalletEntity wallet) {
        return new WalletResponse(
                wallet.getId(),
                wallet.getWalletReference(),
                wallet.getCustomerReference(),
                wallet.getCurrency(),
                wallet.getStatus(),
                DateTimeFormatter.ISO_INSTANT.format(wallet.getCreatedAt()));
    }
}
