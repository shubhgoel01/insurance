package com.healthdekho.service.recommendation;

import java.util.List;

import com.healthdekho.service.recommendation.RecommendationPreparation.Product;

public record RecommendationGenerationResult(
        RecommendationPreparation preparation,
        String promptVersion,
        String configuredModelId,
        String reportedModel,
        List<Recommendation> recommendations) {

    public RecommendationGenerationResult {
        recommendations = List.copyOf(recommendations);
    }

    public record Recommendation(Product product, int rankOrder, String recommendationReason, String suitability) {
    }
}
