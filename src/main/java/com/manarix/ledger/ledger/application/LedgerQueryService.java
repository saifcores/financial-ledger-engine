package com.manarix.ledger.ledger.application;

import com.manarix.ledger.ledger.infrastructure.FinancialTransactionEntity;
import com.manarix.ledger.ledger.infrastructure.FinancialTransactionRepository;
import com.manarix.ledger.ledger.infrastructure.LedgerEntryEntity;
import com.manarix.ledger.ledger.infrastructure.LedgerEntryRepository;
import com.manarix.ledger.shared.application.BusinessRejection;
import com.manarix.ledger.shared.application.ErrorCodes;
import com.manarix.ledger.transaction.api.EntryResponse;
import com.manarix.ledger.transaction.api.TransactionResponse;
import com.manarix.ledger.wallet.api.BalanceResponse;
import com.manarix.ledger.wallet.api.WalletResponse;
import com.manarix.ledger.wallet.infrastructure.LedgerAccountEntity;
import com.manarix.ledger.wallet.infrastructure.LedgerAccountRepository;
import com.manarix.ledger.wallet.infrastructure.WalletBalanceEntity;
import com.manarix.ledger.wallet.infrastructure.WalletBalanceRepository;
import com.manarix.ledger.wallet.infrastructure.WalletEntity;
import com.manarix.ledger.wallet.infrastructure.WalletRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LedgerQueryService {

    private final WalletRepository wallets;
    private final WalletBalanceRepository balances;
    private final LedgerAccountRepository accounts;
    private final FinancialTransactionRepository transactions;
    private final LedgerEntryRepository entries;

    public LedgerQueryService(
            WalletRepository wallets,
            WalletBalanceRepository balances,
            LedgerAccountRepository accounts,
            FinancialTransactionRepository transactions,
            LedgerEntryRepository entries) {
        this.wallets = wallets;
        this.balances = balances;
        this.accounts = accounts;
        this.transactions = transactions;
        this.entries = entries;
    }

    @Transactional(readOnly = true)
    public WalletResponse wallet(UUID walletId) {
        return WalletResponse.from(requireWallet(walletId));
    }

    @Transactional(readOnly = true)
    public BalanceResponse balance(UUID walletId) {
        WalletEntity wallet = requireWallet(walletId);
        WalletBalanceEntity balance = balances.findById(walletId)
                .orElseThrow(() -> new IllegalStateException(
                        "Missing balance projection for " + walletId));
        return new BalanceResponse(
                walletId,
                wallet.getCurrency(),
                balance.getLedgerBalance(),
                balance.getAvailableBalance());
    }

    @Transactional(readOnly = true)
    public List<EntryResponse> walletEntries(UUID walletId) {
        requireWallet(walletId);
        LedgerAccountEntity account = accounts.findByWalletId(walletId)
                .orElseThrow(() -> new IllegalStateException(
                        "Missing liability account for " + walletId));
        return entries.findByAccountIdOrderByCreatedAtAscIdAsc(account.getId())
                .stream()
                .map(entry -> EntryResponse.from(
                        entry, account.getAccountReference()))
                .toList();
    }

    @Transactional(readOnly = true)
    public TransactionResponse transaction(UUID transactionId) {
        return TransactionResponse.from(requireTransaction(transactionId));
    }

    @Transactional(readOnly = true)
    public List<EntryResponse> transactionEntries(UUID transactionId) {
        requireTransaction(transactionId);
        return entries.findByTransactionIdOrderByCreatedAtAscIdAsc(transactionId)
                .stream()
                .map(this::toEntry)
                .toList();
    }

    private EntryResponse toEntry(LedgerEntryEntity entry) {
        String reference = accounts.findById(entry.getAccountId())
                .map(LedgerAccountEntity::getAccountReference)
                .orElseThrow(() -> new IllegalStateException(
                        "Missing account " + entry.getAccountId()));
        return EntryResponse.from(entry, reference);
    }

    private WalletEntity requireWallet(UUID walletId) {
        return wallets.findById(walletId).orElseThrow(() -> new BusinessRejection(
                404,
                ErrorCodes.WALLET_NOT_FOUND,
                "Wallet not found",
                "The wallet does not exist."));
    }

    private FinancialTransactionEntity requireTransaction(UUID transactionId) {
        return transactions.findById(transactionId).orElseThrow(
                () -> new BusinessRejection(
                        404,
                        ErrorCodes.TRANSACTION_NOT_FOUND,
                        "Transaction not found",
                        "The transaction does not exist."));
    }
}
