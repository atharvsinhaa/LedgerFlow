package com.atharvsinha.ledgerflow.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class TransactionFlowIntegrationTest extends IntegrationTestSupport {

    @Test
    void depositWithdrawAndTransfer() throws Exception {
        TestUser alice = registerAndLogin();
        TestUser bob = registerAndLogin();
        UUID aliceInr = openAccount(alice, "INR");
        UUID bobInr = openAccount(bob, "INR");

        deposit(alice, aliceInr, "1000.00", newKey())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("COMPLETED")))
                .andExpect(jsonPath("$.type", is("DEPOSIT")));
        withdraw(alice, aliceInr, "100.50", newKey()).andExpect(status().isCreated());
        transfer(alice, aliceInr, bobInr, "250.25", newKey())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("COMPLETED")));

        assertThat(balance(alice, aliceInr)).isEqualByComparingTo("649.25");
        assertThat(balance(bob, bobInr)).isEqualByComparingTo("250.25");
    }

    @Test
    void insufficientFundsIsRecordedAsFailedAndMovesNoMoney() throws Exception {
        TestUser alice = registerAndLogin();
        TestUser bob = registerAndLogin();
        UUID aliceInr = openAccount(alice, "INR");
        UUID bobInr = openAccount(bob, "INR");
        deposit(alice, aliceInr, "50.00", newKey()).andExpect(status().isCreated());

        transfer(alice, aliceInr, bobInr, "50.01", newKey())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status", is("FAILED")))
                .andExpect(jsonPath("$.failureReason", is("Insufficient funds")));

        assertThat(balance(alice, aliceInr)).isEqualByComparingTo("50.00");
        assertThat(balance(bob, bobInr)).isEqualByComparingTo("0.00");
    }

    @Test
    void cannotMoveMoneyOutOfSomeoneElsesAccount() throws Exception {
        TestUser alice = registerAndLogin();
        TestUser mallory = registerAndLogin();
        UUID aliceInr = openAccount(alice, "INR");
        UUID malloryInr = openAccount(mallory, "INR");
        deposit(alice, aliceInr, "500.00", newKey()).andExpect(status().isCreated());

        transfer(mallory, aliceInr, malloryInr, "100.00", newKey()).andExpect(status().isNotFound());
        withdraw(mallory, aliceInr, "100.00", newKey()).andExpect(status().isNotFound());

        assertThat(balance(alice, aliceInr)).isEqualByComparingTo("500.00");
    }

    @Test
    void transfersRequireSameCurrency() throws Exception {
        TestUser alice = registerAndLogin();
        UUID aliceInr = openAccount(alice, "INR");
        UUID aliceUsd = openAccount(alice, "USD");
        deposit(alice, aliceInr, "500.00", newKey()).andExpect(status().isCreated());

        transfer(alice, aliceInr, aliceUsd, "10.00", newKey())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("CURRENCY_MISMATCH")));
    }

    @Test
    void invalidAmountsAreRejected() throws Exception {
        TestUser alice = registerAndLogin();
        UUID aliceInr = openAccount(alice, "INR");

        deposit(alice, aliceInr, "-5.00", newKey()).andExpect(status().isBadRequest());
        deposit(alice, aliceInr, "1.001", newKey()).andExpect(status().isBadRequest());
        deposit(alice, aliceInr, "5000000.00", newKey())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("AMOUNT_LIMIT_EXCEEDED")));
    }

    @Test
    void frozenAccountCannotSendOrReceive() throws Exception {
        TestUser alice = registerAndLogin();
        TestUser bob = registerAndLogin();
        UUID aliceInr = openAccount(alice, "INR");
        UUID bobInr = openAccount(bob, "INR");
        deposit(alice, aliceInr, "300.00", newKey()).andExpect(status().isCreated());
        String admin = adminBearer();

        mvc.perform(post("/api/admin/accounts/" + bobInr + "/freeze").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("FROZEN")));

        transfer(alice, aliceInr, bobInr, "10.00", newKey())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("ACCOUNT_FROZEN")));

        mvc.perform(post("/api/admin/accounts/" + bobInr + "/unfreeze").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk());
        transfer(alice, aliceInr, bobInr, "10.00", newKey()).andExpect(status().isCreated());
    }

    @Test
    void statementListsLedgerEntriesNewestFirst() throws Exception {
        TestUser alice = registerAndLogin();
        UUID aliceInr = openAccount(alice, "INR");
        deposit(alice, aliceInr, "100.00", newKey()).andExpect(status().isCreated());
        withdraw(alice, aliceInr, "30.00", newKey()).andExpect(status().isCreated());

        mvc.perform(get("/api/accounts/" + aliceInr + "/statement").header(HttpHeaders.AUTHORIZATION, alice.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].direction", is("DEBIT")))
                .andExpect(jsonPath("$.content[0].balanceAfter", is(70.0)))
                .andExpect(jsonPath("$.content[1].direction", is("CREDIT")))
                .andExpect(jsonPath("$.content[1].transactionType", is("DEPOSIT")));
    }

    @Test
    void adminCanReverseATransferExactlyOnce() throws Exception {
        TestUser alice = registerAndLogin();
        TestUser bob = registerAndLogin();
        UUID aliceInr = openAccount(alice, "INR");
        UUID bobInr = openAccount(bob, "INR");
        deposit(alice, aliceInr, "1000.00", newKey()).andExpect(status().isCreated());
        MvcResult sent = transfer(alice, aliceInr, bobInr, "400.00", newKey())
                .andExpect(status().isCreated()).andReturn();
        String transferId = idOf(sent);
        String admin = adminBearer();

        mvc.perform(post("/api/admin/transactions/" + transferId + "/reverse")
                        .header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Sent to wrong account\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type", is("REVERSAL")))
                .andExpect(jsonPath("$.reversalOf", is(transferId)));

        assertThat(balance(alice, aliceInr)).isEqualByComparingTo("1000.00");
        assertThat(balance(bob, bobInr)).isEqualByComparingTo("0.00");

        mvc.perform(get("/api/transactions/" + transferId).header(HttpHeaders.AUTHORIZATION, alice.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("REVERSED")));

        mvc.perform(post("/api/admin/transactions/" + transferId + "/reverse")
                        .header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"again\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("NOT_REVERSIBLE")));
    }

    @Test
    void ledgerReconcilesAndAuditTrailIsWritten() throws Exception {
        TestUser alice = registerAndLogin();
        UUID aliceInr = openAccount(alice, "INR");
        deposit(alice, aliceInr, "75.00", newKey()).andExpect(status().isCreated());
        String admin = adminBearer();

        mvc.perform(get("/api/admin/reconciliation").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanced", is(true)))
                .andExpect(jsonPath("$.mismatchedAccounts", hasSize(0)));

        mvc.perform(get("/api/admin/audit-logs").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action", is("TRANSACTION_COMPLETED")));
    }
}
