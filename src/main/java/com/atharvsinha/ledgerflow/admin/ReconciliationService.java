package com.atharvsinha.ledgerflow.admin;

import com.atharvsinha.ledgerflow.account.AccountRepository;
import com.atharvsinha.ledgerflow.ledger.EntryDirection;
import com.atharvsinha.ledgerflow.ledger.LedgerEntryRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Proves the books are correct:
 * <ol>
 *   <li>Per currency, all balances (customer + settlement) sum to exactly zero (double-entry invariant).</li>
 *   <li>Every account's stored balance equals sum(credits) - sum(debits) of its ledger entries.</li>
 * </ol>
 * REPEATABLE_READ gives one consistent snapshot even while transfers keep running.
 */
@Service
public class ReconciliationService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public ReconciliationService(AccountRepository accountRepository,
                                 LedgerEntryRepository ledgerEntryRepository) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReconciliationReport reconcile() {
        List<ReconciliationReport.CurrencyTotal> totals = accountRepository.sumBalancesByCurrency().stream()
                .map(t -> new ReconciliationReport.CurrencyTotal(t.getCurrency(), t.getTotal(),
                        t.getTotal().signum() == 0))
                .toList();

        Map<UUID, BigDecimal> credits = toMap(ledgerEntryRepository.sumByAccountAndDirection(EntryDirection.CREDIT));
        Map<UUID, BigDecimal> debits = toMap(ledgerEntryRepository.sumByAccountAndDirection(EntryDirection.DEBIT));

        List<AccountRepository.AccountBalance> balances = accountRepository.findAllBalances();
        List<ReconciliationReport.AccountMismatch> mismatches = new ArrayList<>();
        for (AccountRepository.AccountBalance account : balances) {
            BigDecimal ledgerBalance = credits.getOrDefault(account.getAccountId(), BigDecimal.ZERO)
                    .subtract(debits.getOrDefault(account.getAccountId(), BigDecimal.ZERO));
            if (ledgerBalance.compareTo(account.getBalance()) != 0) {
                mismatches.add(new ReconciliationReport.AccountMismatch(account.getAccountId(),
                        account.getBalance(), ledgerBalance));
            }
        }

        boolean balanced = mismatches.isEmpty()
                && totals.stream().allMatch(ReconciliationReport.CurrencyTotal::zero);
        return new ReconciliationReport(Instant.now(), balanced, balances.size(), totals, mismatches);
    }

    private static Map<UUID, BigDecimal> toMap(List<LedgerEntryRepository.AccountTotal> rows) {
        return rows.stream().collect(Collectors.toMap(LedgerEntryRepository.AccountTotal::getAccountId,
                LedgerEntryRepository.AccountTotal::getTotal));
    }
}
