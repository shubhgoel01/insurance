package com.healthdekho.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

public record AvailableInsuranceProductResponse(
        UUID productId,
        String productCode,
        String policyName,
        String policyType,
        int termMonths,
        BigDecimal sumInsured,
        String premiumFrequency,
        BigDecimal premiumAmount) {
}
