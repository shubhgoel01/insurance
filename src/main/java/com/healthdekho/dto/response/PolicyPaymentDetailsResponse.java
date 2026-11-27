package com.healthdekho.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.healthdekho.enums.PolicyPaymentStatus;

public record PolicyPaymentDetailsResponse(
        String policyNumber,
        String customerName,
        String policyName,
        int termMonths,
        LocalDate startDate,
        LocalDate maturityDate,
        BigDecimal totalPremiumPayable,
        BigDecimal totalPremiumPaid,
        BigDecimal totalRemainingPremiumAmount,
        PolicyPaymentStatus policyPaymentStatus) {
}
