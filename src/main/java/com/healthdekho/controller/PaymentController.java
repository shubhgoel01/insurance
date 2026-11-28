package com.healthdekho.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.healthdekho.dto.request.PaymentRequest;
import com.healthdekho.dto.response.PaymentResponse;
import com.healthdekho.dto.response.PaymentSubmissionResponse;
import com.healthdekho.dto.response.PolicyPaymentDetailsResponse;
import com.healthdekho.dto.response.PremiumInstallmentResponse;
import com.healthdekho.service.PaymentService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@CrossOrigin(origins = "http://localhost:5173", allowedHeaders = {HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE})
@RequestMapping("/api/policies/by-number/{policyNumber}")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @GetMapping
    public PolicyPaymentDetailsResponse getPolicyDetails(@PathVariable String policyNumber,
            @AuthenticationPrincipal UUID customerId) {
        return paymentService.getPolicyDetails(policyNumber, customerId);
    }

    @GetMapping("/installments")
    public List<PremiumInstallmentResponse> getInstallmentSchedule(@PathVariable String policyNumber,
            @AuthenticationPrincipal UUID customerId) {
        return paymentService.getInstallmentSchedule(policyNumber, customerId);
    }

    @GetMapping("/payments")
    public List<PaymentResponse> getPaymentHistory(@PathVariable String policyNumber,
            @AuthenticationPrincipal UUID customerId) {
        return paymentService.getPaymentHistory(policyNumber, customerId);
    }

    @PostMapping(path = "/payments", consumes = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentSubmissionResponse submitPayment(@PathVariable String policyNumber,
            @AuthenticationPrincipal UUID customerId, @Valid @RequestBody PaymentRequest request) {
        return paymentService.submitPayment(policyNumber, customerId, request);
    }
}
