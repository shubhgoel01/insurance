package com.healthdekho.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PolicyResponse(
        String policyNumber,
        String policyName,
        String policyType,
        int termMonths,
        LocalDate startDate,
        LocalDate maturityDate,
        String premiumFrequency,
        BigDecimal premiumAmount,
        BigDecimal sumInsured,
        String policyStatus) {
}
