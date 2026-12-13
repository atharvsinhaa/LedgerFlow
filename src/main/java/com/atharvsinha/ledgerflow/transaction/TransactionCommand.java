package com.atharvsinha.ledgerflow.transaction;

import com.atharvsinha.ledgerflow.security.AuthenticatedUser;
import java.math.BigDecimal;
import java.util.UUID;

/** Internal, validated description of a money movement, independent of the HTTP layer. */
public record TransactionCommand(TransactionType type, UUID sourceAccountId, UUID destinationAccountId,
                                 BigDecimal amount, String description, String idempotencyKey,
                                 AuthenticatedUser actor) {

    public static TransactionCommand deposit(UUID accountId, BigDecimal amount, String description, String key,
                                             AuthenticatedUser actor) {
        return new TransactionCommand(TransactionType.DEPOSIT, null, accountId, amount, description, key, actor);
    }

    public static TransactionCommand withdrawal(UUID accountId, BigDecimal amount, String description, String key,
                                                AuthenticatedUser actor) {
        return new TransactionCommand(TransactionType.WITHDRAWAL, accountId, null, amount, description, key, actor);
    }

    public static TransactionCommand transfer(UUID sourceId, UUID destinationId, BigDecimal amount,
                                              String description, String key, AuthenticatedUser actor) {
        return new TransactionCommand(TransactionType.TRANSFER, sourceId, destinationId, amount, description, key,
                actor);
    }
}
