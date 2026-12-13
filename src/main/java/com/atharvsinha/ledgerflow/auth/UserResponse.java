package com.atharvsinha.ledgerflow.auth;

import com.atharvsinha.ledgerflow.user.Role;
import com.atharvsinha.ledgerflow.user.User;
import java.time.Instant;
import java.util.UUID;

public record UserResponse(UUID id, String email, String fullName, Role role, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole(),
                user.getCreatedAt());
    }
}
