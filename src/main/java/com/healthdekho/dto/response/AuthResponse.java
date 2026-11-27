package com.healthdekho.dto.response;

public record AuthResponse(String accessToken, String tokenType, long expiresIn) {
}
