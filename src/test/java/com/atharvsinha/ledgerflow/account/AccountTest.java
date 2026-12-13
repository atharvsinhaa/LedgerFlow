package com.atharvsinha.ledgerflow.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.atharvsinha.ledgerflow.common.BusinessRuleException;
import com.atharvsinha.ledgerflow.common.Currency;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountTest {

    @Test
    void newAccountStartsEmptyAndActive() {
        Account account = Account.openUserAccount(UUID.randomUUID(), Currency.INR);

        assertThat(account.getBalance()).isEqualByComparingTo("0.00");
        assertThat(account.isActive()).isTrue();
        assertThat(account.isSystem()).isFalse();
    }

    @Test
    void creditAndDebitMoveTheBalance() {
        Account account = Account.openUserAccount(UUID.randomUUID(), Currency.INR);

        account.credit(new BigDecimal("150.50"));
        account.debit(new BigDecimal("50.25"));

        assertThat(account.getBalance()).isEqualByComparingTo("100.25");
    }

    @Test
    void customerAccountCannotGoNegative() {
        Account account = Account.openUserAccount(UUID.randomUUID(), Currency.INR);
        account.credit(new BigDecimal("10.00"));

        assertThat(account.canDebit(new BigDecimal("10.01"))).isFalse();
        assertThatThrownBy(() -> account.debit(new BigDecimal("10.01")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Insufficient funds");
        assertThat(account.getBalance()).isEqualByComparingTo("10.00");
    }

    @Test
    void freezeAndUnfreeze() {
        Account account = Account.openUserAccount(UUID.randomUUID(), Currency.USD);

        account.freeze();
        assertThat(account.isActive()).isFalse();
        account.unfreeze();
        assertThat(account.isActive()).isTrue();
    }
}
