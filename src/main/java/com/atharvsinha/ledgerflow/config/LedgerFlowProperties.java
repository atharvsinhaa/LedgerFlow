package com.atharvsinha.ledgerflow.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Type-safe, validated binding of the {@code ledgerflow.*} settings in application.yml. */
@Validated
@ConfigurationProperties(prefix = "ledgerflow")
public record LedgerFlowProperties(
        @Valid @NotNull Security security,
        @Valid @NotNull Admin admin,
        @Valid @NotNull Transactions transactions) {

    public record Security(@Valid @NotNull Jwt jwt) {
    }

    public record Jwt(@NotBlank String secret, @Positive long expirationMinutes, @NotBlank String issuer) {
    }

    public record Admin(@NotBlank String email, @NotBlank String password) {
    }

    public record Transactions(@NotNull @Positive BigDecimal maxAmount) {
    }
}
