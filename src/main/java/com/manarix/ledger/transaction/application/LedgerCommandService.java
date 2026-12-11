package com.manarix.ledger.transaction.application;

import com.manarix.ledger.shared.api.HttpReply;
import com.manarix.ledger.shared.application.BusinessRejection;
import com.manarix.ledger.shared.application.DeadlockRetry;
import com.manarix.ledger.shared.application.ErrorCodes;
import com.manarix.ledger.shared.domain.Currency;
import org.springframework.stereotype.Service;

@Service
public class LedgerCommandService {

    private final PostingTransaction posting;

    public LedgerCommandService(PostingTransaction posting) {
        this.posting = posting;
    }

    public HttpReply credit(CreditCommand command) {
        requireKey(command.idempotencyKey());
        requireAmount(command.amount());
        requireXof(command.currency());
        return DeadlockRetry.run(() -> posting.credit(command));
    }

    public HttpReply debit(DebitCommand command) {
        requireKey(command.idempotencyKey());
        requireAmount(command.amount());
        requireXof(command.currency());
        return DeadlockRetry.run(() -> posting.debit(command));
    }

    public HttpReply transfer(TransferCommand command) {
        requireKey(command.idempotencyKey());
        requireAmount(command.amount());
        requireXof(command.currency());
        if (command.sourceWalletId().equals(command.destinationWalletId())) {
            throw validation(
                    "Source and destination wallets must be different.");
        }
        return DeadlockRetry.run(() -> posting.transfer(command));
    }

    public HttpReply reversal(ReversalCommand command) {
        requireKey(command.idempotencyKey());
        if (command.reason() != null && command.reason().trim().length() > 512) {
            throw validation("The reversal reason is too long.");
        }
        return DeadlockRetry.run(() -> posting.reversal(command));
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank() || key.length() > 128) {
            throw validation("Idempotency-Key is required and limited to 128 characters.");
        }
    }

    private static void requireAmount(long amount) {
        if (amount <= 0) {
            throw validation("Amount must be strictly positive.");
        }
    }

    private static void requireXof(Currency currency) {
        if (currency != Currency.XOF) {
            throw new BusinessRejection(
                    422,
                    ErrorCodes.CURRENCY_MISMATCH,
                    "Currency mismatch",
                    "Only XOF is supported.");
        }
    }

    private static BusinessRejection validation(String detail) {
        return new BusinessRejection(
                400,
                ErrorCodes.VALIDATION_ERROR,
                "Validation failed",
                detail);
    }
}
