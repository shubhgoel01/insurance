package com.healthdekho.exception;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.HandlerMapping;

import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.healthdekho.controller.AuthController;

import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

@RestControllerAdvice(assignableTypes = AuthController.class)
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handleValidation(MethodArgumentNotValidException exception, HttpServletRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));

        return validationProblem(errors, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail handleUnreadableRequest(HttpMessageNotReadableException exception, HttpServletRequest request) {
        if (exception.getCause() instanceof MismatchedInputException mismatch && mismatch.getPath().size() == 1) {
            String field = mismatch.getPath().getFirst().getFieldName();
            if (field != null) {
                String message = switch (field) {
                    case "fullName", "email", "password", "phone" -> "Expected a JSON string.";
                    case "dateOfBirth" -> "Provide a valid date in YYYY-MM-DD format.";
                    default -> null;
                };
                if (message != null) {
                    return validationProblem(Map.of(field, message), request);
                }
            }
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Provide a valid JSON request body.");
    }

    @ExceptionHandler(BadRequestException.class)
    ProblemDetail handleBadRequest(BadRequestException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(DuplicateCustomerEmailException.class)
    ProblemDetail handleDuplicateEmail(DuplicateCustomerEmailException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler({BadCredentialsException.class, UsernameNotFoundException.class})
    ProblemDetail handleInvalidCredentials() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Invalid email or password.");
    }

    @ExceptionHandler({InternalAuthenticationServiceException.class, JwtEncodingException.class})
    ProblemDetail handleLoginFailure(RuntimeException exception) {
        log.error("Customer login failed (type={})", exception.getClass().getSimpleName());
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Customer login could not be completed.");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class, PersistenceException.class})
    ProblemDetail handleDatabaseFailure(RuntimeException exception) {
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(exception);
        String sqlState = cause instanceof SQLException sqlException ? sqlException.getSQLState() : null;
        log.error("Customer registration database failure (type={}, SQLSTATE={})",
                exception.getClass().getSimpleName(), sqlState);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Customer registration could not be completed.");
    }

    private ProblemDetail validationProblem(Map<String, String> errors, HttpServletRequest request) {
        boolean login = "/api/auth/login".equals(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                login ? "Customer login validation failed." : "Customer registration validation failed.");
        problem.setProperty("errors", errors);
        return problem;
    }
}
