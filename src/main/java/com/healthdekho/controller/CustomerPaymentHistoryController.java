package com.healthdekho.controller;

import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import com.healthdekho.dto.response.CustomerPaymentHistoryResponse;
import com.healthdekho.service.PaymentService;

import lombok.RequiredArgsConstructor;

@RestController
@CrossOrigin(origins = "http://localhost:5173", allowedHeaders = {HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE})
@RequiredArgsConstructor
public class CustomerPaymentHistoryController {

    private static final String PAGINATION_ERROR =
            "Provide a non-negative integer page and an integer page size between 1 and 100 within the supported range.";

    private final PaymentService paymentService;

    @GetMapping("/api/payments/history")
    public CustomerPaymentHistoryResponse.Page getHistory(@AuthenticationPrincipal UUID customerId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, PAGINATION_ERROR);
        }
        return paymentService.getCustomerPaymentHistory(customerId, PageRequest.of(page, size));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ProblemDetail handleInvalidPage() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, PAGINATION_ERROR);
    }
}
