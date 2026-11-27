package com.healthdekho.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.healthdekho.enums.PaymentMethod;
import com.healthdekho.enums.PolicyPaymentStatus;

public record PaymentSubmissionResponse(
        String policyNumber,
        LocalDate paymentDate,
        Instant createdAt,
        PaymentMethod paymentMethod,
        BigDecimal totalAmountPaid,
        PolicyPaymentStatus policyPaymentStatus,
        List<PaymentAllocationResponse> allocations) {
}
