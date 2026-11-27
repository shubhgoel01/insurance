package com.healthdekho.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

import com.healthdekho.enums.PaymentStatus;

public record PaymentAllocationResponse(
        int installmentNumber,
        UUID installmentId,
        String transactionReference,
        BigDecimal amountPaid,
        BigDecimal premiumApplied,
        BigDecimal penaltyAmount,
        BigDecimal cumulativePremiumPaid,
        BigDecimal outstandingPremium,
        PaymentStatus paymentStatus) {
}
