package com.atharvsinha.ledgerflow.transaction;

import com.atharvsinha.ledgerflow.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Money-movement endpoints. Every POST requires an {@code Idempotency-Key} header: sending the same
 * request again with the same key returns the original result instead of moving money twice.
 */
@RestController
@RequestMapping("/api/transactions")
@Tag(name = "Transactions")
public class TransactionController {

    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    public static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PostMapping("/deposits")
    @Operation(summary = "Deposit money into one of my accounts")
    public ResponseEntity<TransactionResponse> deposit(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
            @Valid @RequestBody DepositRequest request) {
        return toResponse(transactionService.execute(TransactionCommand.deposit(request.accountId(),
                request.amount(), request.description(), idempotencyKey, user)));
    }

    @PostMapping("/withdrawals")
    @Operation(summary = "Withdraw money from one of my accounts")
    public ResponseEntity<TransactionResponse> withdraw(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
            @Valid @RequestBody WithdrawalRequest request) {
        return toResponse(transactionService.execute(TransactionCommand.withdrawal(request.accountId(),
                request.amount(), request.description(), idempotencyKey, user)));
    }

    @PostMapping("/transfers")
    @Operation(summary = "Transfer money from my account to any account in the same currency")
    public ResponseEntity<TransactionResponse> transfer(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        return toResponse(transactionService.execute(TransactionCommand.transfer(request.sourceAccountId(),
                request.destinationAccountId(), request.amount(), request.description(), idempotencyKey, user)));
    }

    @GetMapping("/{transactionId}")
    @Operation(summary = "Get a transaction I initiated or that touched one of my accounts")
    public TransactionResponse get(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user,
                                   @PathVariable UUID transactionId) {
        return transactionService.get(transactionId, user);
    }

    /**
     * 201 for a completed transaction, 422 for a recorded business failure (e.g. insufficient funds).
     * A replay returns the same status as the original, plus the Idempotent-Replayed header.
     */
    private static ResponseEntity<TransactionResponse> toResponse(TransactionResult result) {
        HttpStatus status = result.transaction().status() == TransactionStatus.FAILED
                ? HttpStatus.UNPROCESSABLE_ENTITY : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .header(REPLAYED_HEADER, String.valueOf(result.replayed()))
                .body(result.transaction());
    }
}
