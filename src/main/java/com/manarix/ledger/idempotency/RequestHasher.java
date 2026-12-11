package com.manarix.ledger.idempotency;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import com.manarix.ledger.shared.domain.Currency;

public final class RequestHasher {

    private RequestHasher() {
    }

    public static String credit(UUID walletId, long amount, Currency currency) {
        return sha256("credit|" + walletId + "|" + amount + "|" + currency);
    }

    public static String debit(UUID walletId, long amount, Currency currency) {
        return sha256("debit|" + walletId + "|" + amount + "|" + currency);
    }

    public static String transfer(
            UUID sourceWalletId,
            UUID destinationWalletId,
            long amount,
            Currency currency) {
        return sha256("transfer|" + sourceWalletId + "|"
                + destinationWalletId + "|" + amount + "|" + currency);
    }

    public static String reversal(UUID transactionId, String reason) {
        String normalized = reason == null ? "" : reason.trim();
        return sha256("reversal|" + transactionId + "|" + normalized);
    }

    static String sha256(String canonical) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
