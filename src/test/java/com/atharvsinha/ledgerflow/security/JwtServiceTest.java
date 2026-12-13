package com.atharvsinha.ledgerflow.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.atharvsinha.ledgerflow.config.LedgerFlowProperties;
import com.atharvsinha.ledgerflow.user.Role;
import com.atharvsinha.ledgerflow.user.User;
import io.jsonwebtoken.JwtException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class JwtServiceTest {

    private static final String SECRET = "dGVzdC1vbmx5LXNlY3JldC1rZXktZm9yLWxlZGdlcmZsb3ctdW5pdC1hbmQtaW50ZWdyYXRpb24tdGVzdHM=";
    private static final String OTHER_SECRET = "YW5vdGhlci1zZWNyZXQta2V5LXRoYXQtaXMtZGVmaW5pdGVseS1sb25nLWVub3VnaA==";

    private static LedgerFlowProperties properties(String secret) {
        return new LedgerFlowProperties(
                new LedgerFlowProperties.Security(new LedgerFlowProperties.Jwt(secret, 60, "ledgerflow")),
                new LedgerFlowProperties.Admin("admin@x.dev", "pw"),
                new LedgerFlowProperties.Transactions(new BigDecimal("1000")));
    }

    private static User user() {
        User user = new User("alice@example.com", "hash", "Alice", Role.USER);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }

    @Test
    void tokenRoundTrip() {
        JwtService jwtService = new JwtService(properties(SECRET));
        User user = user();

        AuthenticatedUser parsed = jwtService.parse(jwtService.generateToken(user));

        assertThat(parsed.id()).isEqualTo(user.getId());
        assertThat(parsed.email()).isEqualTo("alice@example.com");
        assertThat(parsed.role()).isEqualTo(Role.USER);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String token = new JwtService(properties(OTHER_SECRET)).generateToken(user());

        assertThatThrownBy(() -> new JwtService(properties(SECRET)).parse(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void tokenWithForgedClaimsIsRejected() {
        JwtService jwtService = new JwtService(properties(SECRET));
        String token = jwtService.generateToken(user());
        String[] parts = token.split("\\.");
        // Attacker edits the payload to become ADMIN but cannot re-sign it without the secret.
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
                .replace("\"role\":\"USER\"", "\"role\":\"ADMIN\"");
        assertThat(payload).contains("\"role\":\"ADMIN\"");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String tampered = parts[0] + "." + forgedPayload + "." + parts[2];

        assertThatThrownBy(() -> jwtService.parse(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void expiredTokenIsRejected() {
        Instant issuedAt = Instant.parse("2026-01-01T00:00:00Z");
        JwtService issuer = new JwtService(properties(SECRET), Clock.fixed(issuedAt, ZoneOffset.UTC));
        JwtService later = new JwtService(properties(SECRET),
                Clock.fixed(issuedAt.plus(Duration.ofMinutes(61)), ZoneOffset.UTC));

        String token = issuer.generateToken(user());

        assertThatThrownBy(() -> later.parse(token)).isInstanceOf(JwtException.class);
    }
}
