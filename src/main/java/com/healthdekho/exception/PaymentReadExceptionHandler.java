package com.healthdekho.exception;

import java.sql.SQLException;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import com.healthdekho.controller.CustomerPaymentHistoryController;
import com.healthdekho.controller.PaymentController;

import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice(assignableTypes = {PaymentController.class, CustomerPaymentHistoryController.class})
public class PaymentReadExceptionHandler {

    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail handleRequestFailure(ResponseStatusException exception) {
        return exception.getBody();
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class})
    ProblemDetail handleInvalidSubmission() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Provide a valid payment request.");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class, PersistenceException.class,
            IllegalArgumentException.class})
    ProblemDetail handlePaymentFailure(RuntimeException exception, HttpServletRequest request) {
        if ("POST".equals(request.getMethod())) {
            return handleSubmissionFailure(exception);
        }
        log.error("Policy payment read failed (type={})", exception.getClass().getSimpleName());
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Policy payment information could not be retrieved.");
    }

    private ProblemDetail handleSubmissionFailure(RuntimeException exception) {
        String sqlState = null;
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && "23505".equals(violation.getSQLState())
                    && "premium_payment_transaction_reference_key".equals(violation.getConstraintName())) {
                return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                        "A payment reference could not be assigned. Please retry.");
            }
            if (cause instanceof SQLException sqlException) {
                sqlState = sqlException.getSQLState();
            }
        }
        log.error("Policy payment submission failed (type={}, SQLSTATE={})",
                exception.getClass().getSimpleName(), sqlState);
        if ("55P03".equals(sqlState) || "40P01".equals(sqlState)) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment processing is temporarily unavailable.");
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Policy payment could not be completed.");
    }
}
