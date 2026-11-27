package com.healthdekho.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PaymentResponse(
        LocalDate paymentDate,
        BigDecimal amountPaid,
        BigDecimal penaltyAmount,
        String transactionReference,
        String paymentMethod) {
}
