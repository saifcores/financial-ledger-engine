package com.manarix.ledger.shared.domain;

public final class UnbalancedJournalException extends RuntimeException {

    public UnbalancedJournalException(String message) {
        super(message);
    }
}
