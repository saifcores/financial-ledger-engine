package com.manarix.ledger.shared.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class MoneyTest {

    @Test
    void addsAndSubtractsExactXofAmounts() {
        Money total = Money.xof(100_000).plus(Money.xof(50_000));
        assertEquals(150_000, total.amount());
        assertEquals(Currency.XOF, total.currency());
        assertEquals(90_000, total.minus(Money.xof(60_000)).amount());
    }

    @Test
    void rejectsAMissingCurrency() {
        assertThrows(NullPointerException.class, () -> new Money(1, null));
    }

    @Test
    void rejectsOverflow() {
        assertThrows(
                ArithmeticException.class,
                () -> Money.xof(Long.MAX_VALUE).plus(Money.xof(1)));
    }
}
