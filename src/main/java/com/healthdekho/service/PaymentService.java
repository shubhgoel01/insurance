package com.healthdekho.service;

import java.util.List;
import java.util.UUID;

import com.healthdekho.dto.request.PaymentRequest;
import com.healthdekho.dto.response.PaymentResponse;
import com.healthdekho.dto.response.PaymentSubmissionResponse;
import com.healthdekho.dto.response.PolicyPaymentDetailsResponse;
import com.healthdekho.dto.response.PremiumInstallmentResponse;

public interface PaymentService {

    PolicyPaymentDetailsResponse getPolicyDetails(String policyNumber, UUID customerId);

    List<PremiumInstallmentResponse> getInstallmentSchedule(String policyNumber, UUID customerId);

    List<PaymentResponse> getPaymentHistory(String policyNumber, UUID customerId);

    PaymentSubmissionResponse submitPayment(String policyNumber, UUID customerId, PaymentRequest request);
}
