package com.healthdekho.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CustomerPaymentHistoryResponse(String policyNumber, LocalDate paymentDate, BigDecimal amountPaid,
        BigDecimal penaltyAmount, String transactionReference, String paymentMethod) {

    public record Page(List<CustomerPaymentHistoryResponse> items, int page, int size, boolean hasNext) {
    }
}
