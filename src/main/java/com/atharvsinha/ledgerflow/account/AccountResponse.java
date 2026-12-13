package com.atharvsinha.ledgerflow.account;

import com.atharvsinha.ledgerflow.common.Currency;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AccountResponse(UUID id, UUID ownerId, AccountType type, Currency currency, BigDecimal balance,
                              AccountStatus status, Instant createdAt) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getOwnerId(), account.getType(), account.getCurrency(),
                account.getBalance(), account.getStatus(), account.getCreatedAt());
    }
}
