package com.healthdekho.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.healthdekho.enums.PaymentStatus;

public record PremiumInstallmentResponse(
        int installmentNumber,
        BigDecimal scheduledPremiumAmount,
        LocalDate dueDate,
        LocalDate gracePeriodEndDate,
        PaymentStatus paymentStatus,
        BigDecimal outstandingPremium,
        BigDecimal applicablePenalty) {
}
