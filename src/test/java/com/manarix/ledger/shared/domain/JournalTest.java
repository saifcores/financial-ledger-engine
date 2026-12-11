package com.manarix.ledger.shared.domain;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class JournalTest {

    @Test
    void acceptsABalancedTransfer() {
        assertDoesNotThrow(() -> Journal.assertBalanced(List.of(
                line(EntrySide.DEBIT, 25_000),
                line(EntrySide.CREDIT, 25_000))));
    }

    @Test
    void rejectsASingleLine() {
        assertThrows(
                UnbalancedJournalException.class,
                () -> Journal.assertBalanced(List.of(line(EntrySide.DEBIT, 1))));
    }

    @Test
    void rejectsUnequalTotals() {
        assertThrows(
                UnbalancedJournalException.class,
                () -> Journal.assertBalanced(List.of(
                        line(EntrySide.DEBIT, 10),
                        line(EntrySide.CREDIT, 9))));
    }

    @Test
    void rejectsANonPositiveAmount() {
        assertThrows(
                UnbalancedJournalException.class,
                () -> new LedgerLine(EntrySide.DEBIT, Money.xof(0)));
    }

    @Test
    void liabilityAndAssetFormulasHaveOppositeSigns() {
        assertEquals(75_000, NormalBalance.CREDIT.signed(25_000, 100_000));
        assertEquals(50_000, NormalBalance.DEBIT.signed(50_000, 0));
    }

    private static LedgerLine line(EntrySide side, long amount) {
        return new LedgerLine(side, Money.xof(amount));
    }
}
