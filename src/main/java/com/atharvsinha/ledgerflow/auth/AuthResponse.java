package com.atharvsinha.ledgerflow.auth;

public record AuthResponse(String accessToken, String tokenType, long expiresInSeconds, UserResponse user) {
}
