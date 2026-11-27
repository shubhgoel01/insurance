package com.healthdekho.service.recommendation;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.Comparator;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import com.healthdekho.dto.request.RecommendationInputRequest;
import com.healthdekho.entity.Customer;
import com.healthdekho.exception.BadRequestException;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.repository.InsuranceProductRepository;
import com.healthdekho.service.recommendation.RecommendationPreparation.Product;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@Service
@Validated
@Transactional(readOnly = true)
public class RecommendationInputService {

    private final CustomerRepository customerRepository;
    private final InsuranceProductRepository productRepository;
    private final Clock clock;

    @Autowired
    public RecommendationInputService(CustomerRepository customerRepository, InsuranceProductRepository productRepository) {
        this(customerRepository, productRepository, Clock.systemDefaultZone());
    }

    RecommendationInputService(CustomerRepository customerRepository, InsuranceProductRepository productRepository,
            Clock clock) {
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.clock = clock;
    }

    public RecommendationPreparation prepare(@NotNull @Valid RecommendationInputRequest request) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof UUID customerId)) {
            throw new AuthenticationCredentialsNotFoundException("An authenticated customer is required.");
        }

        LocalDate dateOfBirth = request.dateOfBirth();
        if (dateOfBirth == null) {
            dateOfBirth = customerRepository.findById(customerId)
                    .map(Customer::getDateOfBirth)
                    .orElseThrow(() -> new AuthenticationCredentialsNotFoundException(
                            "An authenticated customer profile is required."));
        }
        LocalDate today = LocalDate.now(clock);
        if (dateOfBirth.isAfter(today)) {
            throw new BadRequestException("Date of birth cannot be in the future.");
        }
        int age = Period.between(dateOfBirth, today).getYears();

        var products = productRepository.findAvailableForCustomer(customerId).stream()
                .map(product -> new Product(product.getProductId(), product.getProductCode(), product.getPolicyName(),
                        product.getPolicyType(), product.getTermMonths(), product.getSumInsured(),
                        product.getPremiumFrequency(), product.getPremiumAmount()))
                .sorted(Comparator.comparing(Product::productCode))
                .toList();
        return new RecommendationPreparation(customerId, age, request.insuranceGoals(), request.preferredTermMonths(),
                request.preferredInsuranceType(), products);
    }
}
