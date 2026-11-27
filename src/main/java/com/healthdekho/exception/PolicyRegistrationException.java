package com.healthdekho.exception;

import org.springframework.http.HttpStatus;

import lombok.Getter;

@Getter
public class PolicyRegistrationException extends RuntimeException {

    private final HttpStatus status;

    public PolicyRegistrationException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }
}
