package com.atharvsinha.ledgerflow.security;

import com.atharvsinha.ledgerflow.config.LedgerFlowProperties;
import com.atharvsinha.ledgerflow.user.Role;
import com.atharvsinha.ledgerflow.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Issues and verifies HMAC-SHA256 signed access tokens. */
@Service
public class JwtService {

    private final SecretKey key;
    private final Duration expiration;
    private final String issuer;
    private final Clock clock;

    @Autowired
    public JwtService(LedgerFlowProperties properties) {
        this(properties, Clock.systemUTC());
    }

    JwtService(LedgerFlowProperties properties, Clock clock) {
        LedgerFlowProperties.Jwt jwt = properties.security().jwt();
        // Keys.hmacShaKeyFor rejects keys shorter than 256 bits, so a weak secret fails fast at startup.
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwt.secret()));
        this.expiration = Duration.ofMinutes(jwt.expirationMinutes());
        this.issuer = jwt.issuer();
        this.clock = clock;
    }

    public String generateToken(User user) {
        Instant now = clock.instant();
        return Jwts.builder()
                .subject(user.getId().toString())
                .issuer(issuer)
                .claim("email", user.getEmail())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expiration)))
                .signWith(key)
                .compact();
    }

    public long getExpirationSeconds() {
        return expiration.toSeconds();
    }

    /**
     * Verifies signature, issuer and expiry, then builds the principal.
     *
     * @throws JwtException if the token is invalid in any way
     */
    public AuthenticatedUser parse(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(issuer)
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();
        try {
            return new AuthenticatedUser(
                    UUID.fromString(claims.getSubject()),
                    claims.get("email", String.class),
                    Role.valueOf(claims.get("role", String.class)));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new io.jsonwebtoken.MalformedJwtException("Token is missing required claims", e);
        }
    }
}
