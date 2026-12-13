package com.atharvsinha.ledgerflow.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.atharvsinha.ledgerflow.security.AuthenticatedUser;
import com.atharvsinha.ledgerflow.transaction.TransactionCommand;
import com.atharvsinha.ledgerflow.transaction.TransactionResult;
import com.atharvsinha.ledgerflow.transaction.TransactionService;
import com.atharvsinha.ledgerflow.user.Role;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class IdempotencyIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private TransactionService transactionService;

    @Test
    void retryingWithTheSameKeyDoesNotChargeTwice() throws Exception {
        TestUser alice = registerAndLogin();
        UUID account = openAccount(alice, "INR");
        String key = newKey();

        String firstId = idOf(deposit(alice, account, "100.00", key)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andReturn());

        String secondId = idOf(deposit(alice, account, "100.00", key)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn());

        assertThat(secondId).isEqualTo(firstId);
        assertThat(balance(alice, account)).isEqualByComparingTo("100.00");
    }

    @Test
    void reusingAKeyForADifferentRequestIsRejected() throws Exception {
        TestUser alice = registerAndLogin();
        UUID account = openAccount(alice, "INR");
        String key = newKey();
        deposit(alice, account, "100.00", key).andExpect(status().isCreated());

        deposit(alice, account, "999.00", key)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("IDEMPOTENCY_KEY_REUSED")));

        assertThat(balance(alice, account)).isEqualByComparingTo("100.00");
    }

    @Test
    void sameKeyFromDifferentUsersIsIndependent() throws Exception {
        TestUser alice = registerAndLogin();
        TestUser bob = registerAndLogin();
        UUID aliceAccount = openAccount(alice, "INR");
        UUID bobAccount = openAccount(bob, "INR");
        String sharedKey = newKey();

        deposit(alice, aliceAccount, "10.00", sharedKey).andExpect(status().isCreated());
        deposit(bob, bobAccount, "20.00", sharedKey)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "false"));
    }

    @Test
    void missingIdempotencyKeyIsABadRequest() throws Exception {
        TestUser alice = registerAndLogin();
        UUID account = openAccount(alice, "INR");

        mvc.perform(post("/api/transactions/deposits")
                        .header(HttpHeaders.AUTHORIZATION, alice.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"" + account + "\",\"amount\":10}"))
                .andExpect(status().isBadRequest());

        deposit(alice, account, "10.00", "short").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("INVALID_IDEMPOTENCY_KEY")));
    }

    @Test
    void concurrentRequestsWithTheSameKeyCreateExactlyOneTransaction() throws Exception {
        TestUser alice = registerAndLogin();
        UUID account = openAccount(alice, "INR");
        AuthenticatedUser actor = new AuthenticatedUser(alice.id(), alice.email(), Role.USER);
        String key = newKey();
        int threads = 10;

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<TransactionResult>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return transactionService.execute(
                        TransactionCommand.deposit(account, new BigDecimal("250.00"), null, key, actor));
            }));
        }
        start.countDown();

        List<TransactionResult> results = new ArrayList<>();
        for (Future<TransactionResult> future : futures) {
            results.add(future.get());
        }
        pool.shutdown();

        Set<UUID> ids = results.stream().map(r -> r.transaction().id()).collect(Collectors.toSet());
        long originals = results.stream().filter(r -> !r.replayed()).count();

        assertThat(ids).hasSize(1);
        assertThat(originals).isEqualTo(1);
        assertThat(balance(alice, account)).isEqualByComparingTo("250.00");
    }
}
