package com.healthdekho.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.healthdekho.dto.response.RecommendationResponse.RecommendedProduct;

public record RecommendationDetailResponse(
        UUID requestId,
        String insuranceGoals,
        Integer preferredTermMonths,
        String preferredInsuranceType,
        int calculatedAge,
        String modelName,
        String modelVersion,
        String promptVersion,
        Instant requestedAt,
        List<RecommendedProduct> recommendations) {
}
