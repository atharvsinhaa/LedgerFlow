package com.atharvsinha.ledgerflow.security;

import com.atharvsinha.ledgerflow.user.Role;
import java.util.UUID;

/**
 * The caller, as read from a verified JWT. Stored as the Spring Security principal,
 * so controllers get it via {@code @AuthenticationPrincipal} without a database lookup.
 */
public record AuthenticatedUser(UUID id, String email, Role role) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
