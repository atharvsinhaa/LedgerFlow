package com.atharvsinha.ledgerflow.transaction;

import static org.assertj.core.api.Assertions.assertThat;

import com.atharvsinha.ledgerflow.security.AuthenticatedUser;
import com.atharvsinha.ledgerflow.user.Role;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RequestHasherTest {

    private final AuthenticatedUser user = new AuthenticatedUser(UUID.randomUUID(), "a@b.c", Role.USER);
    private final UUID from = UUID.randomUUID();
    private final UUID to = UUID.randomUUID();

    @Test
    void sameRequestGivesSameHash() {
        String first = RequestHasher.hash(TransactionCommand.transfer(from, to, new BigDecimal("10.00"), "rent", "k1", user));
        String second = RequestHasher.hash(TransactionCommand.transfer(from, to, new BigDecimal("10"), "rent", "k2", user));

        assertThat(first).hasSize(64).isEqualTo(second);
    }

    @Test
    void differentAmountGivesDifferentHash() {
        String first = RequestHasher.hash(TransactionCommand.transfer(from, to, new BigDecimal("10.00"), null, "k", user));
        String second = RequestHasher.hash(TransactionCommand.transfer(from, to, new BigDecimal("10.01"), null, "k", user));

        assertThat(first).isNotEqualTo(second);
    }
}
