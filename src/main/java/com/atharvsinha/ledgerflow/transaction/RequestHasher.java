package com.atharvsinha.ledgerflow.transaction;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/** Fingerprint of a request, stored with its idempotency key. */
public final class RequestHasher {

    private RequestHasher() {
    }

    public static String hash(TransactionCommand command) {
        String canonical = String.join("|",
                command.type().name(),
                Objects.toString(command.sourceAccountId(), ""),
                Objects.toString(command.destinationAccountId(), ""),
                command.amount().stripTrailingZeros().toPlainString(),
                Objects.toString(command.description(), ""));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
