package com.healthdekho.dto.response;

import java.math.BigDecimal;

public record AvailableInsuranceProductResponse(
        String productCode,
        String policyName,
        String policyType,
        int termMonths,
        BigDecimal sumInsured,
        String premiumFrequency,
        BigDecimal premiumAmount) {
}
