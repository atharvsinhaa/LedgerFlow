package com.atharvsinha.ledgerflow.admin;

import com.atharvsinha.ledgerflow.common.Currency;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param balanced          true when every check passed
 * @param currencyTotals    sum of all balances per currency (must be exactly 0)
 * @param mismatchedAccounts accounts whose stored balance differs from credits minus debits in the ledger
 */
public record ReconciliationReport(Instant checkedAt, boolean balanced, int accountsChecked,
                                   List<CurrencyTotal> currencyTotals, List<AccountMismatch> mismatchedAccounts) {

    public record CurrencyTotal(Currency currency, BigDecimal totalBalance, boolean zero) {
    }

    public record AccountMismatch(UUID accountId, BigDecimal storedBalance, BigDecimal ledgerBalance) {
    }
}
