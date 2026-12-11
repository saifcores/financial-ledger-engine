package com.manarix.ledger.shared.api;

public final class Correlation {

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private Correlation() {
    }

    public static void set(String correlationId) {
        CURRENT.set(correlationId);
    }

    public static String current() {
        String value = CURRENT.get();
        return value == null ? "unknown" : value;
    }

    public static void clear() {
        CURRENT.remove();
    }
}
