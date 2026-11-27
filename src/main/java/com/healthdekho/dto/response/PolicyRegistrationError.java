package com.healthdekho.dto.response;

import java.time.Instant;

import org.springframework.http.HttpStatus;

public record PolicyRegistrationError(int status, String error, String message, Instant timestamp) {

    public static PolicyRegistrationError of(HttpStatus status, String message) {
        return new PolicyRegistrationError(status.value(), status.getReasonPhrase(), message, Instant.now());
    }
}
