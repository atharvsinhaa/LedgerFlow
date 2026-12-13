package com.atharvsinha.ledgerflow.transaction;

import com.atharvsinha.ledgerflow.account.Account;
import com.atharvsinha.ledgerflow.account.AccountRepository;
import com.atharvsinha.ledgerflow.common.BadRequestException;
import com.atharvsinha.ledgerflow.common.BusinessRuleException;
import com.atharvsinha.ledgerflow.common.NotFoundException;
import com.atharvsinha.ledgerflow.config.LedgerFlowProperties;
import com.atharvsinha.ledgerflow.security.AuthenticatedUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotency layer in front of {@link TransactionProcessor}.
 *
 * <p>Deliberately NOT @Transactional: when two requests with the same key race, the loser's database
 * transaction fails on the unique constraint and is rolled back; we then read the winner's committed
 * result in a fresh transaction and return it, exactly as if the request had been retried later.
 */
@Service
public class TransactionService {

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);
    private static final int WINNER_LOOKUP_ATTEMPTS = 40;
    private static final long WINNER_LOOKUP_DELAY_MS = 50;

    private final TransactionProcessor processor;
    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final BigDecimal maxAmount;

    public TransactionService(TransactionProcessor processor, TransactionRepository transactionRepository,
                              AccountRepository accountRepository, LedgerFlowProperties properties) {
        this.processor = processor;
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.maxAmount = properties.transactions().maxAmount();
    }

    public TransactionResult execute(TransactionCommand rawCommand) {
        TransactionCommand command = normalise(rawCommand);
        String requestHash = RequestHasher.hash(command);

        Optional<LedgerTransaction> existing = findByKey(command);
        if (existing.isPresent()) {
            return replay(existing.get(), requestHash);
        }

        try {
            return new TransactionResult(TransactionResponse.from(processor.process(command, requestHash)), false);
        } catch (DataAccessException | TransactionSystemException e) {
            // Most likely a concurrent request with the same idempotency key committed first.
            LedgerTransaction winner = awaitWinner(command);
            if (winner == null) {
                throw e;
            }
            log.info("Idempotency key {} was processed by a concurrent request; replaying",
                    command.idempotencyKey());
            return replay(winner, requestHash);
        }
    }

    public TransactionResponse reverse(UUID transactionId, String reason, AuthenticatedUser admin) {
        return TransactionResponse.from(processor.reverse(transactionId, reason, admin));
    }

    @Transactional(readOnly = true)
    public TransactionResponse get(UUID transactionId, AuthenticatedUser user) {
        LedgerTransaction tx = transactionRepository.findById(transactionId)
                .filter(t -> user.isAdmin() || user.id().equals(t.getInitiatedBy()) || ownsAnyAccount(t, user))
                .orElseThrow(() -> new NotFoundException("Transaction not found"));
        return TransactionResponse.from(tx);
    }

    private boolean ownsAnyAccount(LedgerTransaction tx, AuthenticatedUser user) {
        return Stream.of(tx.getSourceAccountId(), tx.getDestinationAccountId())
                .filter(Objects::nonNull)
                .map(accountRepository::findById)
                .flatMap(Optional::stream)
                .map(Account::getOwnerId)
                .anyMatch(user.id()::equals);
    }

    private TransactionCommand normalise(TransactionCommand command) {
        String key = command.idempotencyKey() == null ? "" : command.idempotencyKey().trim();
        if (key.length() < 8 || key.length() > 100) {
            throw new BadRequestException("INVALID_IDEMPOTENCY_KEY",
                    "Header 'Idempotency-Key' is required and must be 8-100 characters (a UUID is recommended)");
        }
        if (command.amount() == null || command.amount().signum() <= 0) {
            throw new BadRequestException("INVALID_AMOUNT", "Amount must be greater than zero");
        }
        BigDecimal amount;
        try {
            amount = command.amount().setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new BadRequestException("INVALID_AMOUNT", "Amount can have at most 2 decimal places");
        }
        if (amount.compareTo(maxAmount) > 0) {
            throw new BusinessRuleException("AMOUNT_LIMIT_EXCEEDED",
                    "Amount exceeds the per-transaction limit of " + maxAmount.toPlainString());
        }
        String description = command.description() == null || command.description().isBlank()
                ? null : command.description().trim();
        return new TransactionCommand(command.type(), command.sourceAccountId(), command.destinationAccountId(),
                amount, description, key, command.actor());
    }

    private Optional<LedgerTransaction> findByKey(TransactionCommand command) {
        return transactionRepository.findByInitiatedByAndIdempotencyKey(command.actor().id(),
                command.idempotencyKey());
    }

    private TransactionResult replay(LedgerTransaction tx, String requestHash) {
        if (!tx.getRequestHash().equals(requestHash)) {
            throw new BusinessRuleException("IDEMPOTENCY_KEY_REUSED",
                    "This Idempotency-Key was already used for a different request");
        }
        return new TransactionResult(TransactionResponse.from(tx), true);
    }

    private LedgerTransaction awaitWinner(TransactionCommand command) {
        for (int attempt = 0; attempt < WINNER_LOOKUP_ATTEMPTS; attempt++) {
            Optional<LedgerTransaction> winner = findByKey(command);
            if (winner.isPresent()) {
                return winner.get();
            }
            try {
                Thread.sleep(WINNER_LOOKUP_DELAY_MS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }
}
