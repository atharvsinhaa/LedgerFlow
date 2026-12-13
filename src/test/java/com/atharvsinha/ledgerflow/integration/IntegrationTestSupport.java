package com.atharvsinha.ledgerflow.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Boots the full application (security, controllers, JPA, Flyway) against the test database
 * and drives it over HTTP with MockMvc. Every test creates its own users, so tests are independent.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTestSupport {

    protected static final String ADMIN_EMAIL = "admin@test.ledgerflow.dev";
    protected static final String ADMIN_PASSWORD = "AdminPass123";

    @Autowired
    protected MockMvc mvc;

    protected record TestUser(UUID id, String email, String token) {
        String bearer() {
            return "Bearer " + token;
        }
    }

    protected TestUser registerAndLogin() throws Exception {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        MvcResult registered = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Test User","email":"%s","password":"Password123"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID id = UUID.fromString(JsonPath.read(registered.getResponse().getContentAsString(), "$.id"));
        return new TestUser(id, email, login(email, "Password123"));
    }

    protected String login(String email, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    protected String adminBearer() throws Exception {
        return "Bearer " + login(ADMIN_EMAIL, ADMIN_PASSWORD);
    }

    protected UUID openAccount(TestUser user, String currency) throws Exception {
        MvcResult result = mvc.perform(post("/api/accounts")
                        .header(HttpHeaders.AUTHORIZATION, user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"" + currency + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.id"));
    }

    protected ResultActions deposit(TestUser user, UUID accountId, String amount, String key) throws Exception {
        return mvc.perform(post("/api/transactions/deposits")
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"accountId":"%s","amount":%s}
                        """.formatted(accountId, amount)));
    }

    protected ResultActions withdraw(TestUser user, UUID accountId, String amount, String key) throws Exception {
        return mvc.perform(post("/api/transactions/withdrawals")
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"accountId":"%s","amount":%s}
                        """.formatted(accountId, amount)));
    }

    protected ResultActions transfer(TestUser user, UUID from, UUID to, String amount, String key) throws Exception {
        return mvc.perform(post("/api/transactions/transfers")
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourceAccountId":"%s","destinationAccountId":"%s","amount":%s,"description":"test"}
                        """.formatted(from, to, amount)));
    }

    protected BigDecimal balance(TestUser user, UUID accountId) throws Exception {
        MvcResult result = mvc.perform(get("/api/accounts/" + accountId)
                        .header(HttpHeaders.AUTHORIZATION, user.bearer()))
                .andExpect(status().isOk())
                .andReturn();
        Object value = JsonPath.read(result.getResponse().getContentAsString(), "$.balance");
        return new BigDecimal(value.toString());
    }

    protected static String newKey() {
        return UUID.randomUUID().toString();
    }

    protected static String idOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }
}
