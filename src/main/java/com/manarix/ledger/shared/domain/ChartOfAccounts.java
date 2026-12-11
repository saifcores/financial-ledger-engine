package com.manarix.ledger.shared.domain;

import java.util.UUID;

public final class ChartOfAccounts {

    public static final UUID CLEARING_ACCOUNT_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000001");

    public static final String CLEARING_REFERENCE = "SYS-CLEARING-XOF";

    private ChartOfAccounts() {
    }
}
