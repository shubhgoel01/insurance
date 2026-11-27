package com.healthdekho.exception;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import com.healthdekho.config.BedrockModelConfigurationException;
import com.healthdekho.controller.RecommendationController;
import com.healthdekho.service.recommendation.RecommendationGenerationException;

import jakarta.persistence.PersistenceException;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice(assignableTypes = RecommendationController.class)
public class RecommendationExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handleInvalidFields(MethodArgumentNotValidException exception) {
        Map<String, String> errors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        var problem = invalidRequest();
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, ConstraintViolationException.class})
    ProblemDetail invalidRequest() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Provide valid recommendation inputs.");
    }

    @ExceptionHandler(BadRequestException.class)
    ProblemDetail handleBadRequest(BadRequestException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail handleReadStatus(ResponseStatusException exception) {
        return exception.getBody();
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<Void> handleAuthenticationFailure() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer").build();
    }

    @ExceptionHandler(RecommendationGenerationException.class)
    ProblemDetail handleGenerationFailure(RecommendationGenerationException exception) {
        return switch (exception.getReason()) {
            case MODEL_NOT_CONFIGURED -> handleMissingConfiguration();
            case PROVIDER_FAILURE -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                    "The recommendation provider could not complete the request.");
            case INVALID_RESPONSE -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                    "The recommendation provider returned an invalid response.");
        };
    }

    @ExceptionHandler(BedrockModelConfigurationException.class)
    ProblemDetail handleMissingConfiguration() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The recommendation service is unavailable because model configuration is incomplete.");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class, PersistenceException.class,
            IllegalStateException.class})
    ProblemDetail handlePersistenceFailure(RuntimeException exception) {
        log.error("Recommendation request failed (type={})", exception.getClass().getSimpleName());
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "The recommendation request could not be completed.");
    }
}
