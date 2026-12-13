package com.atharvsinha.ledgerflow.transaction;

import com.atharvsinha.ledgerflow.account.Account;
import com.atharvsinha.ledgerflow.account.AccountRepository;
import com.atharvsinha.ledgerflow.account.SettlementAccounts;
import com.atharvsinha.ledgerflow.audit.AuditAction;
import com.atharvsinha.ledgerflow.audit.AuditService;
import com.atharvsinha.ledgerflow.common.BusinessRuleException;
import com.atharvsinha.ledgerflow.common.NotFoundException;
import com.atharvsinha.ledgerflow.ledger.EntryDirection;
import com.atharvsinha.ledgerflow.ledger.LedgerEntry;
import com.atharvsinha.ledgerflow.ledger.LedgerEntryRepository;
import com.atharvsinha.ledgerflow.security.AuthenticatedUser;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The core of LedgerFlow. Each public method is ONE database transaction that:
 * <ol>
 *   <li>locks the affected account rows (SELECT ... FOR UPDATE) in a fixed global order,</li>
 *   <li>inserts the transaction row, which claims the idempotency key (unique constraint),</li>
 *   <li>moves the money and writes the two ledger entries,</li>
 *   <li>writes the audit record.</li>
 * </ol>
 * Either all of it commits or none of it does.
 *
 * <p>Lock ordering rule (prevents deadlocks): customer accounts first, sorted by id, then settlement
 * accounts. Every code path follows it, so two transactions can never wait on each other in a cycle.
 */
@Component
public class TransactionProcessor {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final SettlementAccounts settlementAccounts;
    private final AuditService auditService;

    public TransactionProcessor(AccountRepository accountRepository, TransactionRepository transactionRepository,
                                LedgerEntryRepository ledgerEntryRepository, SettlementAccounts settlementAccounts,
                                AuditService auditService) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.settlementAccounts = settlementAccounts;
        this.auditService = auditService;
    }

    @Transactional
    public LedgerTransaction process(TransactionCommand command, String requestHash) {
        AuthenticatedUser actor = command.actor();
        Account source;
        Account destination;

        switch (command.type()) {
            case DEPOSIT -> {
                destination = lockOwnedCustomerAccount(command.destinationAccountId(), actor);
                source = lockAccount(settlementAccounts.idFor(destination.getCurrency()));
            }
            case WITHDRAWAL -> {
                source = lockOwnedCustomerAccount(command.sourceAccountId(), actor);
                destination = lockAccount(settlementAccounts.idFor(source.getCurrency()));
            }
            case TRANSFER -> {
                UUID sourceId = command.sourceAccountId();
                UUID destinationId = command.destinationAccountId();
                if (sourceId.equals(destinationId)) {
                    throw new BusinessRuleException("SAME_ACCOUNT", "Source and destination must be different");
                }
                if (settlementAccounts.isSettlementAccount(sourceId)
                        || settlementAccounts.isSettlementAccount(destinationId)) {
                    throw new NotFoundException("Account not found");
                }
                Map<UUID, Account> locked = lockInOrder(sourceId, destinationId);
                source = locked.get(sourceId);
                destination = locked.get(destinationId);
                requireOwnership(source, actor);
                if (source.getCurrency() != destination.getCurrency()) {
                    throw new BusinessRuleException("CURRENCY_MISMATCH",
                            "Cannot transfer between " + source.getCurrency() + " and "
                                    + destination.getCurrency() + " accounts");
                }
            }
            default -> throw new BusinessRuleException("UNSUPPORTED_TYPE",
                    "Use the reversal endpoint for reversals");
        }

        requireActive(source);
        requireActive(destination);

        LedgerTransaction tx = LedgerTransaction.pending(command.type(), command.amount(), source.getCurrency(),
                source.getId(), destination.getId(), command.idempotencyKey(), requestHash, actor.id(),
                command.description(), null);
        // Flush now so a duplicate idempotency key fails here, before any money moves.
        transactionRepository.saveAndFlush(tx);

        if (!source.canDebit(command.amount())) {
            // A business failure is still recorded (and is replayed for the same idempotency key).
            tx.fail("Insufficient funds");
            auditService.record(actor.id(), AuditAction.TRANSACTION_FAILED, "TRANSACTION", tx.getId(),
                    command.type() + " " + command.amount() + " " + tx.getCurrency() + ": insufficient funds");
            return tx;
        }

        postDoubleEntry(tx, source, destination, command.amount());
        tx.complete();
        auditService.record(actor.id(), AuditAction.TRANSACTION_COMPLETED, "TRANSACTION", tx.getId(),
                command.type() + " " + command.amount() + " " + tx.getCurrency());
        return tx;
    }

    /** Admin-only: undo a completed transaction by posting the opposite movement. */
    @Transactional
    public LedgerTransaction reverse(UUID transactionId, String reason, AuthenticatedUser admin) {
        // Lock the original first so two admins cannot reverse it at the same time.
        LedgerTransaction original = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(() -> new NotFoundException("Transaction not found"));
        if (original.getType() == TransactionType.REVERSAL) {
            throw new BusinessRuleException("NOT_REVERSIBLE", "A reversal cannot itself be reversed");
        }
        if (original.getStatus() != TransactionStatus.COMPLETED) {
            throw new BusinessRuleException("NOT_REVERSIBLE",
                    "Only COMPLETED transactions can be reversed (current status: " + original.getStatus() + ")");
        }

        // Money flows back: from the original destination to the original source.
        Map<UUID, Account> locked = lockInOrder(original.getDestinationAccountId(), original.getSourceAccountId());
        Account source = locked.get(original.getDestinationAccountId());
        Account destination = locked.get(original.getSourceAccountId());
        if (!source.canDebit(original.getAmount())) {
            throw new BusinessRuleException("INSUFFICIENT_FUNDS",
                    "The account that received the money no longer holds enough to reverse it");
        }

        LedgerTransaction reversal = LedgerTransaction.pending(TransactionType.REVERSAL, original.getAmount(),
                original.getCurrency(), source.getId(), destination.getId(), "reversal-" + original.getId(),
                "reversal-" + original.getId(), admin.id(), reason, original.getId());
        transactionRepository.saveAndFlush(reversal);

        postDoubleEntry(reversal, source, destination, original.getAmount());
        reversal.complete();
        original.markReversed();
        auditService.record(admin.id(), AuditAction.TRANSACTION_REVERSED, "TRANSACTION", original.getId(),
                "reversalId=" + reversal.getId() + ", reason=" + reason);
        return reversal;
    }

    private void postDoubleEntry(LedgerTransaction tx, Account from, Account to, BigDecimal amount) {
        from.debit(amount);
        to.credit(amount);
        ledgerEntryRepository.save(new LedgerEntry(tx, from.getId(), EntryDirection.DEBIT, amount, from.getBalance()));
        ledgerEntryRepository.save(new LedgerEntry(tx, to.getId(), EntryDirection.CREDIT, amount, to.getBalance()));
    }

    private Account lockOwnedCustomerAccount(UUID accountId, AuthenticatedUser actor) {
        if (settlementAccounts.isSettlementAccount(accountId)) {
            throw new NotFoundException("Account not found");
        }
        Account account = lockAccount(accountId);
        requireOwnership(account, actor);
        return account;
    }

    private Account lockAccount(UUID accountId) {
        return accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new NotFoundException("Account not found"));
    }

    /** Locks accounts following the global order: customer accounts sorted by id, settlement accounts last. */
    private Map<UUID, Account> lockInOrder(UUID... accountIds) {
        Map<UUID, Account> locked = new LinkedHashMap<>();
        Stream.of(accountIds)
                .distinct()
                .sorted(Comparator.comparing((UUID id) -> settlementAccounts.isSettlementAccount(id))
                        .thenComparing(Comparator.naturalOrder()))
                .forEach(id -> locked.put(id, lockAccount(id)));
        return locked;
    }

    private static void requireOwnership(Account account, AuthenticatedUser actor) {
        if (!actor.isAdmin() && !actor.id().equals(account.getOwnerId())) {
            // 404 rather than 403: do not reveal that someone else's account exists.
            throw new NotFoundException("Account not found");
        }
    }

    private static void requireActive(Account account) {
        if (!account.isActive()) {
            throw new BusinessRuleException("ACCOUNT_FROZEN", "Account " + account.getId() + " is frozen");
        }
    }
}
