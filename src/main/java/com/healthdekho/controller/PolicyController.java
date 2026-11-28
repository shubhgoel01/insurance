package com.healthdekho.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.healthdekho.dto.response.AvailableInsuranceProductResponse;
import com.healthdekho.dto.response.PolicyResponse;
import com.healthdekho.service.PolicyService;

import lombok.RequiredArgsConstructor;

@RestController
@CrossOrigin(origins = "http://localhost:5173", allowedHeaders = {HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE})
@RequestMapping("/api")
@RequiredArgsConstructor
public class PolicyController {

    private final PolicyService policyService;

    @GetMapping("/policies")
    public List<PolicyResponse> getPolicies(@AuthenticationPrincipal UUID customerId) {
        return policyService.getPolicies(customerId);
    }

    @GetMapping("/products/available")
    public List<AvailableInsuranceProductResponse> getAvailableProducts(@AuthenticationPrincipal UUID customerId) {
        return policyService.getAvailableProducts(customerId);
    }
}
