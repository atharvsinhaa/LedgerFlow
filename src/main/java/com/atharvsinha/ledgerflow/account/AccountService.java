package com.atharvsinha.ledgerflow.account;

import com.atharvsinha.ledgerflow.audit.AuditAction;
import com.atharvsinha.ledgerflow.audit.AuditService;
import com.atharvsinha.ledgerflow.common.BusinessRuleException;
import com.atharvsinha.ledgerflow.common.ConflictException;
import com.atharvsinha.ledgerflow.common.NotFoundException;
import com.atharvsinha.ledgerflow.common.PageResponse;
import com.atharvsinha.ledgerflow.ledger.LedgerEntryRepository;
import com.atharvsinha.ledgerflow.ledger.StatementEntryResponse;
import com.atharvsinha.ledgerflow.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final AuditService auditService;

    public AccountService(AccountRepository accountRepository, LedgerEntryRepository ledgerEntryRepository,
                          AuditService auditService) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.auditService = auditService;
    }

    @Transactional
    public AccountResponse open(AuthenticatedUser user, CreateAccountRequest request) {
        if (accountRepository.existsByOwnerIdAndCurrency(user.id(), request.currency())) {
            throw new ConflictException("ACCOUNT_EXISTS",
                    "You already have a " + request.currency() + " account");
        }
        Account account = accountRepository.save(Account.openUserAccount(user.id(), request.currency()));
        auditService.record(user.id(), AuditAction.ACCOUNT_OPENED, "ACCOUNT", account.getId(),
                "currency=" + account.getCurrency());
        return AccountResponse.from(account);
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> listMine(AuthenticatedUser user) {
        return accountRepository.findByOwnerIdOrderByCreatedAtAsc(user.id()).stream()
                .map(AccountResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public AccountResponse get(UUID accountId, AuthenticatedUser user) {
        return AccountResponse.from(loadVisible(accountId, user));
    }

    @Transactional(readOnly = true)
    public PageResponse<StatementEntryResponse> statement(UUID accountId, AuthenticatedUser user, Pageable pageable) {
        loadVisible(accountId, user);
        return PageResponse.of(ledgerEntryRepository.findByAccountIdOrderByCreatedAtDesc(accountId, pageable),
                StatementEntryResponse::from);
    }

    @Transactional(readOnly = true)
    public PageResponse<AccountResponse> listAll(Pageable pageable) {
        return PageResponse.of(accountRepository.findByAccountType(AccountType.USER, pageable), AccountResponse::from);
    }

    @Transactional
    public AccountResponse freeze(UUID accountId, AuthenticatedUser admin) {
        Account account = lockCustomerAccount(accountId);
        account.freeze();
        auditService.record(admin.id(), AuditAction.ACCOUNT_FROZEN, "ACCOUNT", accountId, null);
        return AccountResponse.from(account);
    }

    @Transactional
    public AccountResponse unfreeze(UUID accountId, AuthenticatedUser admin) {
        Account account = lockCustomerAccount(accountId);
        account.unfreeze();
        auditService.record(admin.id(), AuditAction.ACCOUNT_UNFROZEN, "ACCOUNT", accountId, null);
        return AccountResponse.from(account);
    }

    /** Lock the row so a freeze cannot interleave with a transfer that is in progress. */
    private Account lockCustomerAccount(UUID accountId) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new NotFoundException("Account not found"));
        if (account.isSystem()) {
            throw new BusinessRuleException("SYSTEM_ACCOUNT", "System accounts cannot be frozen");
        }
        return account;
    }

    /**
     * Customers only see their own accounts. Other people's accounts return 404 (not 403),
     * so the API does not reveal which account ids exist.
     */
    private Account loadVisible(UUID accountId, AuthenticatedUser user) {
        return accountRepository.findById(accountId)
                .filter(a -> user.isAdmin() || (!a.isSystem() && user.id().equals(a.getOwnerId())))
                .orElseThrow(() -> new NotFoundException("Account not found"));
    }
}
