package com.healthdekho.exception;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.healthdekho.controller.PolicyRegistrationController;
import com.healthdekho.dto.response.PolicyRegistrationError;

import jakarta.persistence.PersistenceException;
import lombok.extern.slf4j.Slf4j;

@RestControllerAdvice(assignableTypes = PolicyRegistrationController.class)
@Slf4j
public class PolicyRegistrationExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<PolicyRegistrationError> handleValidation(MethodArgumentNotValidException exception) {
        var field = exception.getBindingResult().getFieldError();
        return error(HttpStatus.BAD_REQUEST, field == null ? "Invalid policy registration request."
                : field.getDefaultMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<PolicyRegistrationError> handleUnreadableRequest() {
        return error(HttpStatus.BAD_REQUEST, "Provide a valid JSON body with a UUID productId and ISO startDate.");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<PolicyRegistrationError> handleUnsupportedMediaType() {
        return error(HttpStatus.BAD_REQUEST, "Provide an application/json request body.");
    }

    @ExceptionHandler(BadRequestException.class)
    ResponseEntity<PolicyRegistrationError> handleBadRequest(BadRequestException exception) {
        return error(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(PolicyRegistrationException.class)
    ResponseEntity<PolicyRegistrationError> handleRegistrationFailure(PolicyRegistrationException exception) {
        return error(exception.getStatus(), exception.getMessage());
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class, PersistenceException.class})
    ResponseEntity<PolicyRegistrationError> handleDatabaseFailure(RuntimeException exception) {
        log.error("Policy registration database failure (type={})", exception.getClass().getSimpleName());
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Policy registration could not be completed.");
    }

    private ResponseEntity<PolicyRegistrationError> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(PolicyRegistrationError.of(status, message));
    }
}
