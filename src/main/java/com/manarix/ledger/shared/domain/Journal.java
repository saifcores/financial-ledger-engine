package com.manarix.ledger.shared.domain;

import java.util.List;

public final class Journal {

    private Journal() {
    }

    public static void assertBalanced(List<LedgerLine> lines) {
        if (lines == null || lines.size() < 2) {
            throw new UnbalancedJournalException(
                    "A posted journal needs at least two lines");
        }
        Currency currency = null;
        long debits = 0;
        long credits = 0;
        for (LedgerLine line : lines) {
            if (currency == null) {
                currency = line.money().currency();
            } else if (currency != line.money().currency()) {
                throw new UnbalancedJournalException(
                        "A journal cannot mix currencies");
            }
            if (line.side() == EntrySide.DEBIT) {
                debits = Math.addExact(debits, line.money().amount());
            } else {
                credits = Math.addExact(credits, line.money().amount());
            }
        }
        if (debits != credits) {
            throw new UnbalancedJournalException(
                    "Debits and credits are not equal");
        }
    }
}
