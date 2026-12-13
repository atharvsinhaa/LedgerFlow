package com.atharvsinha.ledgerflow.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.atharvsinha.ledgerflow.account.Account;
import com.atharvsinha.ledgerflow.account.AccountRepository;
import com.atharvsinha.ledgerflow.admin.ReconciliationReport;
import com.atharvsinha.ledgerflow.admin.ReconciliationService;
import com.atharvsinha.ledgerflow.security.AuthenticatedUser;
import com.atharvsinha.ledgerflow.transaction.TransactionCommand;
import com.atharvsinha.ledgerflow.transaction.TransactionResult;
import com.atharvsinha.ledgerflow.transaction.TransactionService;
import com.atharvsinha.ledgerflow.transaction.TransactionStatus;
import com.atharvsinha.ledgerflow.user.Role;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The headline test: 1,000 random transfers between 10 accounts, fired from 16 threads at once.
 * Many of them touch the same accounts at the same moment and some must fail for insufficient funds.
 * Afterwards no money may have been created or lost, no balance may be negative, and the ledger
 * must reconcile exactly.
 */
class ConcurrentTransfersIntegrationTest extends IntegrationTestSupport {

    private static final int ACCOUNTS = 10;
    private static final int TRANSFERS = 1_000;
    private static final int THREADS = 16;
    private static final BigDecimal OPENING_BALANCE = new BigDecimal("10000.00");

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private ReconciliationService reconciliationService;

    @Test
    void thousandConcurrentTransfersKeepTheBooksBalanced() throws Exception {
        List<AuthenticatedUser> owners = new ArrayList<>();
        List<UUID> accounts = new ArrayList<>();
        for (int i = 0; i < ACCOUNTS; i++) {
            TestUser user = registerAndLogin();
            UUID accountId = openAccount(user, "EUR");
            deposit(user, accountId, OPENING_BALANCE.toPlainString(), newKey()).andExpect(status().isCreated());
            owners.add(new AuthenticatedUser(user.id(), user.email(), Role.USER));
            accounts.add(accountId);
        }
        BigDecimal expectedTotal = OPENING_BALANCE.multiply(BigDecimal.valueOf(ACCOUNTS));

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<TransactionResult>> futures = new ArrayList<>();
        for (int i = 0; i < TRANSFERS; i++) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            int from = random.nextInt(ACCOUNTS);
            int to = (from + 1 + random.nextInt(ACCOUNTS - 1)) % ACCOUNTS;
            // Up to 4,000 per transfer: large enough that some transfers hit insufficient funds.
            BigDecimal amount = BigDecimal.valueOf(random.nextInt(1, 400_001), 2);
            TransactionCommand command = TransactionCommand.transfer(accounts.get(from), accounts.get(to), amount,
                    "load-test", newKey(), owners.get(from));
            futures.add(pool.submit(() -> {
                start.await();
                return transactionService.execute(command);
            }));
        }
        start.countDown();

        int completed = 0;
        int failed = 0;
        for (Future<TransactionResult> future : futures) {
            TransactionStatus status = future.get(2, TimeUnit.MINUTES).transaction().status();
            if (status == TransactionStatus.COMPLETED) {
                completed++;
            } else if (status == TransactionStatus.FAILED) {
                failed++;
            }
        }
        pool.shutdown();

        List<Account> finalAccounts = accountRepository.findAllById(accounts);
        BigDecimal total = finalAccounts.stream().map(Account::getBalance).reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(completed + failed).isEqualTo(TRANSFERS);
        assertThat(completed).isPositive();
        assertThat(total).isEqualByComparingTo(expectedTotal);
        assertThat(finalAccounts).allSatisfy(a -> assertThat(a.getBalance().signum()).isGreaterThanOrEqualTo(0));

        ReconciliationReport report = reconciliationService.reconcile();
        assertThat(report.mismatchedAccounts()).isEmpty();
        assertThat(report.balanced()).isTrue();
    }
}
