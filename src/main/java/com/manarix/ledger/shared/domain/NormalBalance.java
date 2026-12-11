package com.manarix.ledger.shared.domain;

public enum NormalBalance {
    DEBIT,
    CREDIT;

    public long signed(long debits, long credits) {
        return switch (this) {
            case CREDIT -> Math.subtractExact(credits, debits);
            case DEBIT -> Math.subtractExact(debits, credits);
        };
    }
}
