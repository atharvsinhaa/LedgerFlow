package com.atharvsinha.ledgerflow.audit;

public enum AuditAction {
    USER_REGISTERED,
    ACCOUNT_OPENED,
    ACCOUNT_FROZEN,
    ACCOUNT_UNFROZEN,
    TRANSACTION_COMPLETED,
    TRANSACTION_FAILED,
    TRANSACTION_REVERSED
}
