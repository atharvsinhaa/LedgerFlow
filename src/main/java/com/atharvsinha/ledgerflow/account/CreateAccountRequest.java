package com.atharvsinha.ledgerflow.account;

import com.atharvsinha.ledgerflow.common.Currency;
import jakarta.validation.constraints.NotNull;

public record CreateAccountRequest(@NotNull Currency currency) {
}
