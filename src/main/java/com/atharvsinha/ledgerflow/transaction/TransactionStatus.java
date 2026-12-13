package com.atharvsinha.ledgerflow.transaction;

/**
 * PENDING -> COMPLETED -> (optionally) REVERSED
 * PENDING -> FAILED
 */
public enum TransactionStatus {
    PENDING, COMPLETED, FAILED, REVERSED
}
