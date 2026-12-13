package com.atharvsinha.ledgerflow.transaction;

import com.atharvsinha.ledgerflow.common.BusinessRuleException;
import com.atharvsinha.ledgerflow.common.Currency;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A money movement request and its outcome. Named LedgerTransaction to avoid confusion with
 * database transactions (@Transactional).
 */
@Entity
@Table(name = "transactions")
public class LedgerTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionStatus status;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private Currency currency;

    @Column(name = "source_account_id")
    private UUID sourceAccountId;

    @Column(name = "destination_account_id")
    private UUID destinationAccountId;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    /** SHA-256 of the request body, to detect a key being reused for a different request. */
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "initiated_by", nullable = false)
    private UUID initiatedBy;

    private String description;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "reversal_of")
    private UUID reversalOf;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected LedgerTransaction() {
        // for JPA
    }

    public static LedgerTransaction pending(TransactionType type, BigDecimal amount, Currency currency,
                                            UUID sourceAccountId, UUID destinationAccountId, String idempotencyKey,
                                            String requestHash, UUID initiatedBy, String description,
                                            UUID reversalOf) {
        LedgerTransaction tx = new LedgerTransaction();
        tx.type = type;
        tx.status = TransactionStatus.PENDING;
        tx.amount = amount;
        tx.currency = currency;
        tx.sourceAccountId = sourceAccountId;
        tx.destinationAccountId = destinationAccountId;
        tx.idempotencyKey = idempotencyKey;
        tx.requestHash = requestHash;
        tx.initiatedBy = initiatedBy;
        tx.description = description;
        tx.reversalOf = reversalOf;
        tx.createdAt = Instant.now();
        return tx;
    }

    public void complete() {
        requireStatus(TransactionStatus.PENDING);
        status = TransactionStatus.COMPLETED;
        completedAt = Instant.now();
    }

    public void fail(String reason) {
        requireStatus(TransactionStatus.PENDING);
        status = TransactionStatus.FAILED;
        failureReason = reason;
        completedAt = Instant.now();
    }

    public void markReversed() {
        requireStatus(TransactionStatus.COMPLETED);
        status = TransactionStatus.REVERSED;
    }

    private void requireStatus(TransactionStatus expected) {
        if (status != expected) {
            throw new BusinessRuleException("INVALID_STATE",
                    "Transaction is " + status + ", expected " + expected);
        }
    }

    public UUID getId() {
        return id;
    }

    public TransactionType getType() {
        return type;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Currency getCurrency() {
        return currency;
    }

    public UUID getSourceAccountId() {
        return sourceAccountId;
    }

    public UUID getDestinationAccountId() {
        return destinationAccountId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public UUID getInitiatedBy() {
        return initiatedBy;
    }

    public String getDescription() {
        return description;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public UUID getReversalOf() {
        return reversalOf;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
