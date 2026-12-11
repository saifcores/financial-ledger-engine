package com.manarix.ledger.shared.domain;

public final class CurrencyMismatchException extends RuntimeException {

    public CurrencyMismatchException(Currency left, Currency right) {
        super("Currency mismatch: " + left + " and " + right);
    }
}
