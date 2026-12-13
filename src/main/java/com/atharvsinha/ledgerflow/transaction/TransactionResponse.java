package com.atharvsinha.ledgerflow.transaction;

import com.atharvsinha.ledgerflow.common.Currency;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransactionResponse(UUID id, TransactionType type, TransactionStatus status, BigDecimal amount,
                                  Currency currency, UUID sourceAccountId, UUID destinationAccountId,
                                  String description, String failureReason, UUID reversalOf, Instant createdAt,
                                  Instant completedAt) {

    public static TransactionResponse from(LedgerTransaction tx) {
        return new TransactionResponse(tx.getId(), tx.getType(), tx.getStatus(), tx.getAmount(), tx.getCurrency(),
                tx.getSourceAccountId(), tx.getDestinationAccountId(), tx.getDescription(), tx.getFailureReason(),
                tx.getReversalOf(), tx.getCreatedAt(), tx.getCompletedAt());
    }
}
