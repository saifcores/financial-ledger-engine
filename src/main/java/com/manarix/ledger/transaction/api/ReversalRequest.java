package com.manarix.ledger.transaction.api;

import jakarta.validation.constraints.Size;

public record ReversalRequest(@Size(max = 512) String reason) {
}
