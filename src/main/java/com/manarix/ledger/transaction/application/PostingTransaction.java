package com.manarix.ledger.transaction.application;

import com.manarix.ledger.idempotency.IdempotencyStore;
import com.manarix.ledger.outbox.OutboxWriter;
import com.manarix.ledger.idempotency.IdempotencyStore.IdempotencyRow;
import com.manarix.ledger.idempotency.RequestHasher;
import com.manarix.ledger.ledger.domain.TransactionStatus;
import com.manarix.ledger.ledger.domain.TransactionType;
import com.manarix.ledger.ledger.infrastructure.FinancialTransactionEntity;
import com.manarix.ledger.ledger.infrastructure.FinancialTransactionRepository;
import com.manarix.ledger.ledger.infrastructure.LedgerEntryEntity;
import com.manarix.ledger.ledger.infrastructure.LedgerEntryRepository;
import com.manarix.ledger.shared.api.HttpReply;
import com.manarix.ledger.shared.api.ProblemBodies;
import com.manarix.ledger.shared.application.BusinessRejection;
import com.manarix.ledger.shared.application.ErrorCodes;
import com.manarix.ledger.shared.domain.AccountType;
import com.manarix.ledger.shared.domain.ChartOfAccounts;
import com.manarix.ledger.shared.domain.Currency;
import com.manarix.ledger.shared.domain.EntrySide;
import com.manarix.ledger.shared.domain.Journal;
import com.manarix.ledger.shared.domain.LedgerLine;
import com.manarix.ledger.shared.domain.Money;
import com.manarix.ledger.transaction.api.TransactionResponse;
import com.manarix.ledger.wallet.domain.WalletStatus;
import com.manarix.ledger.wallet.infrastructure.LedgerAccountEntity;
import com.manarix.ledger.wallet.infrastructure.LedgerAccountRepository;
import com.manarix.ledger.wallet.infrastructure.WalletBalanceEntity;
import com.manarix.ledger.wallet.infrastructure.WalletBalanceRepository;
import com.manarix.ledger.wallet.infrastructure.WalletEntity;
import com.manarix.ledger.wallet.infrastructure.WalletRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Service
public class PostingTransaction {

    private static final Logger log =
            LoggerFactory.getLogger(PostingTransaction.class);

    private final JdbcTemplate jdbc;
    private final IdempotencyStore idempotency;
    private final WalletRepository wallets;
    private final LedgerAccountRepository accounts;
    private final WalletBalanceRepository balances;
    private final FinancialTransactionRepository transactions;
    private final LedgerEntryRepository entries;
    private final EntityManager entityManager;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final OutboxWriter outbox;

    public PostingTransaction(
            JdbcTemplate jdbc,
            IdempotencyStore idempotency,
            WalletRepository wallets,
            LedgerAccountRepository accounts,
            WalletBalanceRepository balances,
            FinancialTransactionRepository transactions,
            LedgerEntryRepository entries,
            EntityManager entityManager,
            JsonMapper jsonMapper,
            Clock clock,
            OutboxWriter outbox) {
        this.jdbc = jdbc;
        this.idempotency = idempotency;
        this.wallets = wallets;
        this.accounts = accounts;
        this.balances = balances;
        this.transactions = transactions;
        this.entries = entries;
        this.entityManager = entityManager;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.outbox = outbox;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public HttpReply credit(CreditCommand command) {
        String hash = RequestHasher.credit(
                command.walletId(), command.amount(), command.currency());
        Optional<UUID> reservation = reserve(
                "credit", command.idempotencyKey(), hash);
        if (reservation.isEmpty()) {
            return replay("credit", command.idempotencyKey(), hash);
        }
        try {
            WalletEntity wallet = loadWallet(command.walletId());
            lockWallets(List.of(wallet.getId()));
            ensureOperational(wallet, command.currency());
            requireClearing();
            LedgerAccountEntity liability = walletAccount(wallet.getId());
            FinancialTransactionEntity posted = post(
                    TransactionType.CREDIT,
                    command.amount(),
                    command.currency(),
                    ChartOfAccounts.CLEARING_REFERENCE,
                    wallet.getWalletReference(),
                    null,
                    null,
                    command.initiatedBy(),
                    List.of(
                            new EntryDraft(
                                    ChartOfAccounts.CLEARING_ACCOUNT_ID,
                                    EntrySide.DEBIT,
                                    command.amount()),
                            new EntryDraft(
                                    liability.getId(),
                                    EntrySide.CREDIT,
                                    command.amount())));
            return accept(reservation.get(), posted);
        } catch (BusinessRejection rejection) {
            return reject(
                    reservation.get(), rejection, command.correlationId());
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public HttpReply debit(DebitCommand command) {
        String hash = RequestHasher.debit(
                command.walletId(), command.amount(), command.currency());
        Optional<UUID> reservation = reserve(
                "debit", command.idempotencyKey(), hash);
        if (reservation.isEmpty()) {
            return replay("debit", command.idempotencyKey(), hash);
        }
        try {
            WalletEntity wallet = loadWallet(command.walletId());
            lockWallets(List.of(wallet.getId()));
            ensureOperational(wallet, command.currency());
            requireFunds(wallet.getId(), command.amount());
            requireClearing();
            LedgerAccountEntity liability = walletAccount(wallet.getId());
            FinancialTransactionEntity posted = post(
                    TransactionType.DEBIT,
                    command.amount(),
                    command.currency(),
                    wallet.getWalletReference(),
                    ChartOfAccounts.CLEARING_REFERENCE,
                    null,
                    null,
                    command.initiatedBy(),
                    List.of(
                            new EntryDraft(
                                    liability.getId(),
                                    EntrySide.DEBIT,
                                    command.amount()),
                            new EntryDraft(
                                    ChartOfAccounts.CLEARING_ACCOUNT_ID,
                                    EntrySide.CREDIT,
                                    command.amount())));
            return accept(reservation.get(), posted);
        } catch (BusinessRejection rejection) {
            return reject(
                    reservation.get(), rejection, command.correlationId());
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public HttpReply transfer(TransferCommand command) {
        String hash = RequestHasher.transfer(
                command.sourceWalletId(),
                command.destinationWalletId(),
                command.amount(),
                command.currency());
        Optional<UUID> reservation = reserve(
                "transfer", command.idempotencyKey(), hash);
        if (reservation.isEmpty()) {
            return replay("transfer", command.idempotencyKey(), hash);
        }
        try {
            WalletEntity source = loadWallet(command.sourceWalletId());
            WalletEntity destination = loadWallet(command.destinationWalletId());
            lockWallets(List.of(source.getId(), destination.getId()));
            ensureOperational(source, command.currency());
            ensureOperational(destination, command.currency());
            requireFunds(source.getId(), command.amount());
            LedgerAccountEntity sourceAccount = walletAccount(source.getId());
            LedgerAccountEntity destinationAccount =
                    walletAccount(destination.getId());
            FinancialTransactionEntity posted = post(
                    TransactionType.TRANSFER,
                    command.amount(),
                    command.currency(),
                    source.getWalletReference(),
                    destination.getWalletReference(),
                    null,
                    null,
                    command.initiatedBy(),
                    List.of(
                            new EntryDraft(
                                    sourceAccount.getId(),
                                    EntrySide.DEBIT,
                                    command.amount()),
                            new EntryDraft(
                                    destinationAccount.getId(),
                                    EntrySide.CREDIT,
                                    command.amount())));
            return accept(reservation.get(), posted);
        } catch (BusinessRejection rejection) {
            return reject(
                    reservation.get(), rejection, command.correlationId());
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public HttpReply reversal(ReversalCommand command) {
        String hash = RequestHasher.reversal(
                command.transactionId(), command.reason());
        Optional<UUID> reservation = reserve(
                "reversal", command.idempotencyKey(), hash);
        if (reservation.isEmpty()) {
            return replay("reversal", command.idempotencyKey(), hash);
        }
        try {
            FinancialTransactionEntity original = transactions
                    .findById(command.transactionId())
                    .orElseThrow(() -> rejection(
                            404,
                            ErrorCodes.TRANSACTION_NOT_FOUND,
                            "Transaction not found",
                            "The transaction does not exist."));
            List<LedgerEntryEntity> originalEntries = entries
                    .findByTransactionIdOrderByCreatedAtAscIdAsc(
                            original.getId());
            List<UUID> walletIds = walletIds(originalEntries);
            lockWallets(walletIds);
            if (transactions.existsByReversalOfAndTransactionTypeAndStatus(
                    original.getId(),
                    TransactionType.REVERSAL,
                    TransactionStatus.POSTED)) {
                throw rejection(
                        409,
                        ErrorCodes.ALREADY_REVERSED,
                        "Already reversed",
                        "The transaction has already been fully reversed.");
            }
            for (UUID walletId : walletIds) {
                ensureOperational(
                        loadWallet(walletId), original.getCurrency());
            }
            List<EntryDraft> drafts = new ArrayList<>();
            for (LedgerEntryEntity entry : originalEntries) {
                EntrySide opposite = entry.getEntrySide().opposite();
                drafts.add(new EntryDraft(
                        entry.getAccountId(), opposite, entry.getAmount()));
                UUID walletId = accounts.findById(entry.getAccountId())
                        .map(LedgerAccountEntity::getWalletId)
                        .orElse(null);
                if (walletId != null && opposite == EntrySide.DEBIT) {
                    requireFunds(walletId, entry.getAmount());
                }
            }
            String reason = blankToNull(command.reason());
            FinancialTransactionEntity posted = post(
                    TransactionType.REVERSAL,
                    original.getAmount(),
                    original.getCurrency(),
                    original.getDestinationReference(),
                    original.getSourceReference(),
                    original.getId(),
                    reason,
                    command.initiatedBy(),
                    drafts);
            return accept(reservation.get(), posted);
        } catch (BusinessRejection rejection) {
            return reject(
                    reservation.get(), rejection, command.correlationId());
        }
    }

    private Optional<UUID> reserve(String scope, String key, String hash) {
        jdbc.execute("SET LOCAL lock_timeout = '5s'");
        return idempotency.tryInsert(scope, key, hash);
    }

    private HttpReply replay(String scope, String key, String hash) {
        IdempotencyRow row = idempotency.load(scope, key);
        if (!row.requestHash().equals(hash)) {
            throw rejection(
                    409,
                    ErrorCodes.IDEMPOTENCY_CONFLICT,
                    "Idempotency conflict",
                    "This idempotency key was already used with a different request.");
        }
        if (row.responseStatus() == null || row.responseBody() == null) {
            throw rejection(
                    409,
                    ErrorCodes.IDEMPOTENCY_IN_PROGRESS,
                    "Idempotency in progress",
                    "This idempotency key is reserved without a stored response.");
        }
        JsonNode body = jsonMapper.readTree(row.responseBody());
        return new HttpReply(row.responseStatus(), body);
    }

    private FinancialTransactionEntity post(
            TransactionType type,
            long amount,
            Currency currency,
            String sourceReference,
            String destinationReference,
            UUID reversalOf,
            String reason,
            String initiatedBy,
            List<EntryDraft> drafts) {
        List<LedgerLine> lines = drafts.stream()
                .map(draft -> new LedgerLine(
                        draft.side(), new Money(draft.amount(), currency)))
                .toList();
        Journal.assertBalanced(lines);
        Instant postedAt = clock.instant();
        FinancialTransactionEntity transaction = transactions.saveAndFlush(
                new FinancialTransactionEntity(
                        UUID.randomUUID(),
                        "TXN-" + UUID.randomUUID().toString().replace("-", ""),
                        type,
                        amount,
                        currency,
                        sourceReference,
                        destinationReference,
                        reversalOf,
                        reason,
                        initiatedBy,
                        postedAt));
        entries.saveAllAndFlush(drafts.stream()
                .map(draft -> new LedgerEntryEntity(
                        UUID.randomUUID(),
                        transaction.getId(),
                        draft.accountId(),
                        draft.side(),
                        draft.amount(),
                        currency,
                        postedAt))
                .toList());
        applyWalletEffects(drafts, postedAt);
        return transaction;
    }

    private void applyWalletEffects(List<EntryDraft> drafts, Instant postedAt) {
        for (EntryDraft draft : drafts) {
            LedgerAccountEntity account = accounts.findById(draft.accountId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Missing ledger account " + draft.accountId()));
            if (account.getWalletId() == null) {
                continue;
            }
            long delta = draft.side() == EntrySide.CREDIT
                    ? draft.amount()
                    : Math.negateExact(draft.amount());
            WalletBalanceEntity balance = balances.findById(account.getWalletId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Missing balance for " + account.getWalletId()));
            if (delta < 0 && balance.getAvailableBalance() < -delta) {
                throw new IllegalStateException(
                        "Balance check missed an overdraft");
            }
            balance.apply(delta, postedAt);
        }
        balances.flush();
    }

    private void lockWallets(List<UUID> walletIds) {
        for (UUID walletId : walletIds.stream().distinct().sorted().toList()) {
            balances.lockByWalletId(walletId).orElseThrow(
                    () -> new IllegalStateException(
                            "Missing balance projection for " + walletId));
        }
    }

    private WalletEntity loadWallet(UUID walletId) {
        return wallets.findById(walletId).orElseThrow(() -> rejection(
                404,
                ErrorCodes.WALLET_NOT_FOUND,
                "Wallet not found",
                "The wallet does not exist."));
    }

    private void ensureOperational(WalletEntity wallet, Currency currency) {
        entityManager.refresh(wallet);
        if (wallet.getCurrency() != currency) {
            throw rejection(
                    422,
                    ErrorCodes.CURRENCY_MISMATCH,
                    "Currency mismatch",
                    "The wallet currency does not match the command.");
        }
        if (wallet.getStatus() != WalletStatus.ACTIVE) {
            throw rejection(
                    409,
                    ErrorCodes.WALLET_NOT_ACTIVE,
                    "Wallet not active",
                    "The wallet cannot accept postings.");
        }
    }

    private void requireFunds(UUID walletId, long amount) {
        WalletBalanceEntity balance = balances.findById(walletId)
                .orElseThrow(() -> new IllegalStateException(
                        "Missing balance projection for " + walletId));
        if (balance.getAvailableBalance() < amount) {
            throw rejection(
                    409,
                    ErrorCodes.INSUFFICIENT_FUNDS,
                    "Insufficient funds",
                    "The wallet does not have enough available balance.");
        }
    }

    private void requireClearing() {
        accounts.findById(ChartOfAccounts.CLEARING_ACCOUNT_ID)
                .filter(account ->
                        account.getAccountType() == AccountType.CLEARING_ASSET)
                .orElseThrow(() -> new IllegalStateException(
                        "Clearing account is not seeded"));
    }

    private LedgerAccountEntity walletAccount(UUID walletId) {
        return accounts.findByWalletId(walletId).orElseThrow(
                () -> new IllegalStateException(
                        "Missing liability account for " + walletId));
    }

    private List<UUID> walletIds(List<LedgerEntryEntity> journal) {
        List<UUID> walletIds = new ArrayList<>();
        for (LedgerEntryEntity entry : journal) {
            accounts.findById(entry.getAccountId())
                    .map(LedgerAccountEntity::getWalletId)
                    .ifPresent(walletIds::add);
        }
        return walletIds;
    }

    private HttpReply accept(
            UUID reservationId,
            FinancialTransactionEntity transaction) {
        outbox.appendPosted(transaction);
        TransactionResponse response = TransactionResponse.from(transaction);
        JsonNode body = jsonMapper.valueToTree(response);
        idempotency.complete(
                reservationId,
                transaction.getId(),
                201,
                jsonMapper.writeValueAsString(body));
        log.info(
                "posted transactionId={} type={} correlationId={}",
                transaction.getId(),
                transaction.getTransactionType(),
                com.manarix.ledger.shared.api.Correlation.current());
        return new HttpReply(201, body);
    }

    private HttpReply reject(
            UUID reservationId,
            BusinessRejection rejection,
            String correlationId) {
        ObjectNode body = ProblemBodies.create(
                jsonMapper,
                rejection.status(),
                rejection.code(),
                rejection.title(),
                rejection.getMessage(),
                correlationId);
        idempotency.complete(
                reservationId,
                null,
                rejection.status(),
                jsonMapper.writeValueAsString(body));
        log.info(
                "rejected code={} correlationId={}",
                rejection.code(),
                correlationId);
        return new HttpReply(rejection.status(), body);
    }

    private static BusinessRejection rejection(
            int status,
            String code,
            String title,
            String detail) {
        return new BusinessRejection(status, code, title, detail);
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private record EntryDraft(UUID accountId, EntrySide side, long amount) {
    }
}
