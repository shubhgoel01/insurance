package com.healthdekho.service;

import java.util.List;
import java.util.UUID;

import com.healthdekho.dto.request.PolicyRequest;
import com.healthdekho.dto.response.AvailableInsuranceProductResponse;
import com.healthdekho.dto.response.PolicyRegistrationResponse;
import com.healthdekho.dto.response.PolicyResponse;

public interface PolicyService {

    List<PolicyResponse> getPolicies(UUID customerId);

    List<AvailableInsuranceProductResponse> getAvailableProducts(UUID customerId);

    PolicyRegistrationResponse registerPolicy(UUID customerId, PolicyRequest request);
}
