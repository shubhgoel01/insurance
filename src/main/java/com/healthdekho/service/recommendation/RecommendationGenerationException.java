package com.healthdekho.service.recommendation;

public class RecommendationGenerationException extends RuntimeException {

    public enum Reason {
        MODEL_NOT_CONFIGURED, PROVIDER_FAILURE, INVALID_RESPONSE
    }

    enum ValidationFailure {
        MISSING_RESPONSE, GENERATION_COUNT, MISSING_OUTPUT, TOOL_CALLS, BLANK_OUTPUT, JSON_PARSE,
        RECOMMENDATIONS_SHAPE, ITEM_OR_RANK, PRODUCT_ID, UNAVAILABLE_OR_DUPLICATE_PRODUCT, REQUIRED_TEXT
    }

    private final Reason reason;
    private final ValidationFailure validationFailure;

    RecommendationGenerationException(Reason reason, String message) {
        this(reason, message, null, null);
    }

    RecommendationGenerationException(Reason reason, String message, Throwable cause) {
        this(reason, message, null, cause);
    }

    RecommendationGenerationException(ValidationFailure validationFailure, Throwable cause) {
        this(Reason.INVALID_RESPONSE, "The recommendation provider returned an invalid response.",
                validationFailure, cause);
    }

    private RecommendationGenerationException(Reason reason, String message, ValidationFailure validationFailure,
            Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.validationFailure = validationFailure;
    }

    public Reason getReason() {
        return reason;
    }

    ValidationFailure getValidationFailure() {
        return validationFailure;
    }
}
