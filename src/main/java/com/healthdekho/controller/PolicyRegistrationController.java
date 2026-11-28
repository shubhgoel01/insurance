package com.healthdekho.controller;

import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.healthdekho.dto.request.PolicyRequest;
import com.healthdekho.dto.response.PolicyRegistrationResponse;
import com.healthdekho.service.PolicyService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@CrossOrigin(origins = "http://localhost:5173", allowedHeaders = {HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE})
@RequiredArgsConstructor
public class PolicyRegistrationController {

    private final PolicyService policyService;

    @PostMapping("/api/policies")
    @ResponseStatus(HttpStatus.CREATED)
    public PolicyRegistrationResponse register(@AuthenticationPrincipal UUID customerId,
            @Valid @RequestBody PolicyRequest request) {
        return policyService.registerPolicy(customerId, request);
    }
}
