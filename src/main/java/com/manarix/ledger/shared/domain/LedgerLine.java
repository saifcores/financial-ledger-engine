package com.manarix.ledger.shared.domain;

public record LedgerLine(EntrySide side, Money money) {

    public LedgerLine {
        if (side == null || money == null) {
            throw new IllegalArgumentException("side and money are required");
        }
        if (!money.isPositive()) {
            throw new UnbalancedJournalException(
                    "Entry amounts must be strictly positive");
        }
    }
}
