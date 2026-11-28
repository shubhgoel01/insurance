package com.healthdekho.service;

import java.util.UUID;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.healthdekho.dto.response.CustomerProfileResponse;
import com.healthdekho.repository.CustomerRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CustomerProfileService {

    private final CustomerRepository customerRepository;

    @Transactional(readOnly = true)
    public CustomerProfileResponse getProfile(UUID customerId) {
        return customerRepository.findById(customerId)
                .filter(customer -> "ACTIVE".equals(customer.getCustomerStatus()))
                .map(customer -> new CustomerProfileResponse(customer.getFullName(), customer.getDateOfBirth(),
                        customer.getEmail(), customer.getPhone()))
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("An active customer is required."));
    }
}
