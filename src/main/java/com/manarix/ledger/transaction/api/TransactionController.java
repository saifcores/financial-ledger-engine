package com.manarix.ledger.transaction.api;

import com.manarix.ledger.ledger.application.LedgerQueryService;
import com.manarix.ledger.shared.api.Correlation;
import com.manarix.ledger.shared.api.HttpReply;
import com.manarix.ledger.shared.application.BusinessRejection;
import com.manarix.ledger.shared.application.ErrorCodes;
import com.manarix.ledger.transaction.application.CreditCommand;
import com.manarix.ledger.transaction.application.DebitCommand;
import com.manarix.ledger.transaction.application.LedgerCommandService;
import com.manarix.ledger.transaction.application.ReversalCommand;
import com.manarix.ledger.transaction.application.TransferCommand;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1")
public class TransactionController {

    private final LedgerCommandService commands;
    private final LedgerQueryService queries;

    public TransactionController(
            LedgerCommandService commands,
            LedgerQueryService queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @PostMapping("/transactions/credits")
    public ResponseEntity<JsonNode> credit(
            @RequestHeader(value = "Idempotency-Key", required = false)
            String idempotencyKey,
            @RequestHeader(value = "X-Initiated-By", required = false)
            String initiatedBy,
            @Valid @RequestBody WalletAmountRequest request) {
        return reply(commands.credit(new CreditCommand(
                request.walletId(),
                request.amount(),
                request.currency(),
                idempotencyKey,
                actor(initiatedBy),
                Correlation.current())));
    }

    @PostMapping("/transactions/debits")
    public ResponseEntity<JsonNode> debit(
            @RequestHeader(value = "Idempotency-Key", required = false)
            String idempotencyKey,
            @RequestHeader(value = "X-Initiated-By", required = false)
            String initiatedBy,
            @Valid @RequestBody WalletAmountRequest request) {
        return reply(commands.debit(new DebitCommand(
                request.walletId(),
                request.amount(),
                request.currency(),
                idempotencyKey,
                actor(initiatedBy),
                Correlation.current())));
    }

    @PostMapping("/transactions/transfers")
    public ResponseEntity<JsonNode> transfer(
            @RequestHeader(value = "Idempotency-Key", required = false)
            String idempotencyKey,
            @RequestHeader(value = "X-Initiated-By", required = false)
            String initiatedBy,
            @Valid @RequestBody TransferRequest request) {
        return reply(commands.transfer(new TransferCommand(
                request.sourceWalletId(),
                request.destinationWalletId(),
                request.amount(),
                request.currency(),
                idempotencyKey,
                actor(initiatedBy),
                Correlation.current())));
    }

    @GetMapping("/transactions/{transactionId}")
    public TransactionResponse get(@PathVariable UUID transactionId) {
        return queries.transaction(transactionId);
    }

    @GetMapping("/transactions/{transactionId}/entries")
    public List<EntryResponse> entries(@PathVariable UUID transactionId) {
        return queries.transactionEntries(transactionId);
    }

    @PostMapping("/transactions/{transactionId}/reversals")
    public ResponseEntity<JsonNode> reverse(
            @PathVariable UUID transactionId,
            @RequestHeader(value = "Idempotency-Key", required = false)
            String idempotencyKey,
            @RequestHeader(value = "X-Initiated-By", required = false)
            String initiatedBy,
            @Valid @RequestBody(required = false) ReversalRequest request) {
        String reason = request == null ? null : request.reason();
        return reply(commands.reversal(new ReversalCommand(
                transactionId,
                reason,
                idempotencyKey,
                actor(initiatedBy),
                Correlation.current())));
    }

    private static ResponseEntity<JsonNode> reply(HttpReply reply) {
        MediaType mediaType = reply.status() >= 400
                ? MediaType.APPLICATION_PROBLEM_JSON
                : MediaType.APPLICATION_JSON;
        return ResponseEntity.status(reply.status())
                .contentType(mediaType)
                .body(reply.body());
    }

    private static String actor(String initiatedBy) {
        if (initiatedBy == null || initiatedBy.isBlank()) {
            return "api-client";
        }
        String actor = initiatedBy.trim();
        if (actor.length() > 128) {
            throw new BusinessRejection(
                    400,
                    ErrorCodes.VALIDATION_ERROR,
                    "Validation failed",
                    "X-Initiated-By is limited to 128 characters.");
        }
        return actor;
    }
}
