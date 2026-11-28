package com.healthdekho.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.healthdekho.dto.request.RecommendationInputRequest;
import com.healthdekho.dto.response.RecommendationDetailResponse;
import com.healthdekho.dto.response.RecommendationHistoryResponse;
import com.healthdekho.dto.response.RecommendationResponse;
import com.healthdekho.dto.response.RecommendationResponse.RecommendedProduct;
import com.healthdekho.service.recommendation.RecommendationPersistenceService;
import com.healthdekho.service.recommendation.RecommendationReadService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@CrossOrigin(origins = "http://localhost:5173", allowedHeaders = {HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE})
@RequestMapping("/api/recommendations")
@RequiredArgsConstructor
public class RecommendationController {

    private final RecommendationPersistenceService persistenceService;
    private final RecommendationReadService readService;

    @GetMapping
    public List<RecommendationHistoryResponse> getHistory(@AuthenticationPrincipal UUID customerId) {
        return readService.getHistory(customerId);
    }

    @GetMapping("/{requestId}")
    public RecommendationDetailResponse getDetail(@AuthenticationPrincipal UUID customerId, @PathVariable UUID requestId) {
        return readService.getDetail(customerId, requestId);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public RecommendationResponse generate(@Valid @RequestBody RecommendationInputRequest request) {
        var persisted = persistenceService.generateAndPersist(request);
        var generation = persisted.generation();
        var products = persisted.items().stream().map(item -> {
            var recommendation = item.recommendation();
            var product = recommendation.product();
            return new RecommendedProduct(item.productId(), product.productCode(), product.policyName(), product.policyType(),
                    product.termMonths(), product.sumInsured(), product.premiumFrequency(), product.premiumAmount(),
                    recommendation.recommendationReason(), recommendation.suitability(), recommendation.rankOrder());
        }).toList();
        return new RecommendationResponse(persisted.requestId(), generation.preparation().calculatedAge(), products);
    }
}
