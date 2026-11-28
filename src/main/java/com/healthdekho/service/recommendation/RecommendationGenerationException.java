package com.healthdekho.service.recommendation;

public class RecommendationGenerationException extends RuntimeException {

    public enum Reason {
        MODEL_NOT_CONFIGURED, PROVIDER_FAILURE, INVALID_RESPONSE
    }

    private final Reason reason;

    RecommendationGenerationException(Reason reason, String message) {
        this(reason, message, null);
    }

    RecommendationGenerationException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
