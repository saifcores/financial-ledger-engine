package com.manarix.ledger.wallet.api;

import com.manarix.ledger.ledger.application.LedgerQueryService;
import com.manarix.ledger.transaction.api.EntryResponse;
import com.manarix.ledger.wallet.application.WalletService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/wallets")
public class WalletController {

    private final WalletService wallets;
    private final LedgerQueryService queries;

    public WalletController(WalletService wallets, LedgerQueryService queries) {
        this.wallets = wallets;
        this.queries = queries;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WalletResponse create(@Valid @RequestBody CreateWalletRequest request) {
        return wallets.create(request.customerReference(), request.currency());
    }

    @GetMapping("/{walletId}")
    public WalletResponse get(@PathVariable UUID walletId) {
        return queries.wallet(walletId);
    }

    @GetMapping("/{walletId}/balance")
    public BalanceResponse balance(@PathVariable UUID walletId) {
        return queries.balance(walletId);
    }

    @GetMapping("/{walletId}/entries")
    public List<EntryResponse> entries(@PathVariable UUID walletId) {
        return queries.walletEntries(walletId);
    }
}
