package com.atharvsinha.ledgerflow.admin;

import com.atharvsinha.ledgerflow.account.AccountResponse;
import com.atharvsinha.ledgerflow.account.AccountService;
import com.atharvsinha.ledgerflow.audit.AuditLogResponse;
import com.atharvsinha.ledgerflow.audit.AuditService;
import com.atharvsinha.ledgerflow.common.PageResponse;
import com.atharvsinha.ledgerflow.security.AuthenticatedUser;
import com.atharvsinha.ledgerflow.transaction.TransactionResponse;
import com.atharvsinha.ledgerflow.transaction.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Back-office operations. The whole /api/admin/** path requires ROLE_ADMIN (see SecurityConfig). */
@RestController
@RequestMapping("/api/admin")
@Tag(name = "Admin")
public class AdminController {

    private final AccountService accountService;
    private final TransactionService transactionService;
    private final ReconciliationService reconciliationService;
    private final AuditService auditService;

    public AdminController(AccountService accountService, TransactionService transactionService,
                           ReconciliationService reconciliationService, AuditService auditService) {
        this.accountService = accountService;
        this.transactionService = transactionService;
        this.reconciliationService = reconciliationService;
        this.auditService = auditService;
    }

    @GetMapping("/accounts")
    @Operation(summary = "List all customer accounts")
    public PageResponse<AccountResponse> accounts(@RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return accountService.listAll(PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    @PostMapping("/accounts/{accountId}/freeze")
    @Operation(summary = "Freeze an account (it can no longer send or receive money)")
    public AccountResponse freeze(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser admin,
                                  @PathVariable UUID accountId) {
        return accountService.freeze(accountId, admin);
    }

    @PostMapping("/accounts/{accountId}/unfreeze")
    @Operation(summary = "Unfreeze an account")
    public AccountResponse unfreeze(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser admin,
                                    @PathVariable UUID accountId) {
        return accountService.unfreeze(accountId, admin);
    }

    @PostMapping("/transactions/{transactionId}/reverse")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Reverse a completed transaction (posts the opposite movement)")
    public TransactionResponse reverse(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser admin,
                                       @PathVariable UUID transactionId,
                                       @Valid @RequestBody ReversalRequest request) {
        return transactionService.reverse(transactionId, request.reason().trim(), admin);
    }

    @GetMapping("/reconciliation")
    @Operation(summary = "Verify that the ledger balances")
    public ReconciliationReport reconciliation() {
        return reconciliationService.reconcile();
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "Audit trail, newest first")
    public PageResponse<AuditLogResponse> auditLogs(@RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "50") int size) {
        return auditService.list(PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200)));
    }
}
