package com.healthdekho.dto.response;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record RecommendationResponse(UUID requestId, int calculatedAge, List<RecommendedProduct> recommendations) {

    public record RecommendedProduct(
            UUID productId,
            String productCode,
            String policyName,
            String policyType,
            int termMonths,
            BigDecimal sumInsured,
            String premiumFrequency,
            BigDecimal premiumAmount,
            String recommendationReason,
            String suitability,
            int rankOrder) {
    }
}
