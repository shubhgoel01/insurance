package com.healthdekho.dto.response;

import java.time.Instant;
import java.util.UUID;

public record RecommendationHistoryResponse(UUID requestId, int calculatedAge, Instant requestedAt) {
}
