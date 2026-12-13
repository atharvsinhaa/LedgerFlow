package com.atharvsinha.ledgerflow.transaction;

/** @param replayed true when an earlier result was returned for a repeated idempotency key */
public record TransactionResult(TransactionResponse transaction, boolean replayed) {
}
