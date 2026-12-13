package com.atharvsinha.ledgerflow.account;

import com.atharvsinha.ledgerflow.common.Currency;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Caches the ids of the SYSTEM settlement accounts (seeded by Flyway, never change at runtime).
 */
@Component
public class SettlementAccounts {

    private final AccountRepository repository;
    private final Map<Currency, UUID> idsByCurrency = new ConcurrentHashMap<>();
    private volatile Set<UUID> allIds;

    public SettlementAccounts(AccountRepository repository) {
        this.repository = repository;
    }

    public UUID idFor(Currency currency) {
        return idsByCurrency.computeIfAbsent(currency, c -> repository
                .findIdByTypeAndCurrency(AccountType.SYSTEM, c)
                .orElseThrow(() -> new IllegalStateException("No settlement account for " + c)));
    }

    public boolean isSettlementAccount(UUID accountId) {
        Set<UUID> ids = allIds;
        if (ids == null) {
            ids = Set.copyOf(repository.findIdsByType(AccountType.SYSTEM));
            allIds = ids;
        }
        return ids.contains(accountId);
    }
}
