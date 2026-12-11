package com.manarix.ledger.idempotency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.manarix.ledger.shared.domain.Currency;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RequestHasherTest {

    private final UUID source = UUID.fromString(
            "11111111-1111-1111-1111-111111111111");
    private final UUID destination = UUID.fromString(
            "22222222-2222-2222-2222-222222222222");

    @Test
    void sameTransferIntentHasAStableHash() {
        String first = RequestHasher.transfer(
                source, destination, 25_000, Currency.XOF);
        String second = RequestHasher.transfer(
                source, destination, 25_000, Currency.XOF);
        assertEquals(first, second);
        assertEquals(64, first.length());
    }

    @Test
    void aDifferentAmountChangesTheHash() {
        String original = RequestHasher.transfer(
                source, destination, 25_000, Currency.XOF);
        String changed = RequestHasher.transfer(
                source, destination, 10_000, Currency.XOF);
        assertNotEquals(original, changed);
    }

    @Test
    void reversalReasonIsTrimmedBeforeHashing() {
        UUID transactionId = UUID.randomUUID();
        assertEquals(
                RequestHasher.reversal(transactionId, " duplicate "),
                RequestHasher.reversal(transactionId, "duplicate"));
        assertEquals(
                RequestHasher.reversal(transactionId, null),
                RequestHasher.reversal(transactionId, "  "));
    }
}
