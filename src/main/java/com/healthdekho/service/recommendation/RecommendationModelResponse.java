package com.healthdekho.service.recommendation;

import java.util.List;
import java.util.UUID;

record RecommendationModelResponse(List<RecommendationItem> recommendations) {

    record RecommendationItem(UUID productId, int rankOrder, String recommendationReason, String suitability) {
    }
}
