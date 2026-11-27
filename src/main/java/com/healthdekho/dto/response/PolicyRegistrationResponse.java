package com.healthdekho.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record PolicyRegistrationResponse(
        UUID policyId,
        String policyNumber,
        String policyName,
        LocalDate startDate,
        LocalDate maturityDate,
        String premiumFrequency,
        BigDecimal premiumAmount,
        BigDecimal totalPremiumPayable,
        int installmentCount,
        String message) {
}
