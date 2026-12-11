package com.manarix.ledger.shared.application;

public final class BusinessRejection extends RuntimeException {

    private final int status;
    private final String code;
    private final String title;

    public BusinessRejection(
            int status,
            String code,
            String title,
            String detail) {
        super(detail);
        this.status = status;
        this.code = code;
        this.title = title;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public String title() {
        return title;
    }
}
