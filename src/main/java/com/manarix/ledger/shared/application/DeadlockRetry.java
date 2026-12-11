package com.manarix.ledger.shared.application;

import org.springframework.dao.PessimisticLockingFailureException;

public final class DeadlockRetry {

    private static final int MAX_ATTEMPTS = 3;

    private DeadlockRetry() {
    }

    public static <T> T run(Attempt<T> attempt) {
        int attemptNumber = 0;
        while (true) {
            try {
                return attempt.get();
            } catch (PessimisticLockingFailureException exception) {
                attemptNumber++;
                if (attemptNumber >= MAX_ATTEMPTS) {
                    throw exception;
                }
                try {
                    Thread.sleep(25L * attemptNumber);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw exception;
                }
            }
        }
    }

    @FunctionalInterface
    public interface Attempt<T> {
        T get();
    }
}
