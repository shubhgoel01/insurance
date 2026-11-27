package com.healthdekho.service.recommendation;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record RecommendationPreparation(
        UUID customerId,
        int calculatedAge,
        String insuranceGoals,
        Integer preferredTermMonths,
        String preferredInsuranceType,
        List<Product> eligibleProducts) {

    public RecommendationPreparation {
        eligibleProducts = List.copyOf(eligibleProducts);
    }

    public record Product(
            UUID productId,
            String productCode,
            String policyName,
            String policyType,
            int termMonths,
            BigDecimal sumInsured,
            String premiumFrequency,
            BigDecimal premiumAmount) {
    }
}
