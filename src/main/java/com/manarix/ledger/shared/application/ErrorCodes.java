package com.manarix.ledger.shared.application;

public final class ErrorCodes {

    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String WALLET_NOT_FOUND = "WALLET_NOT_FOUND";
    public static final String TRANSACTION_NOT_FOUND = "TRANSACTION_NOT_FOUND";
    public static final String INSUFFICIENT_FUNDS = "INSUFFICIENT_FUNDS";
    public static final String IDEMPOTENCY_CONFLICT = "IDEMPOTENCY_CONFLICT";
    public static final String IDEMPOTENCY_IN_PROGRESS =
            "IDEMPOTENCY_IN_PROGRESS";
    public static final String ALREADY_REVERSED = "ALREADY_REVERSED";
    public static final String CURRENCY_MISMATCH = "CURRENCY_MISMATCH";
    public static final String WALLET_NOT_ACTIVE = "WALLET_NOT_ACTIVE";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    private ErrorCodes() {
    }
}
