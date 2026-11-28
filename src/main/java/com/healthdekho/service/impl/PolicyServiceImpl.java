package com.healthdekho.service.impl;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.healthdekho.dto.request.PolicyRequest;
import com.healthdekho.dto.response.AvailableInsuranceProductResponse;
import com.healthdekho.dto.response.PolicyRegistrationResponse;
import com.healthdekho.dto.response.PolicyResponse;
import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.entity.Policy;
import com.healthdekho.entity.PremiumInstallment;
import com.healthdekho.exception.BadRequestException;
import com.healthdekho.exception.PolicyRegistrationException;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.repository.InsuranceProductRepository;
import com.healthdekho.repository.PolicyRepository;
import com.healthdekho.repository.PremiumInstallmentRepository;
import com.healthdekho.service.PolicyService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PolicyServiceImpl implements PolicyService {

    private static final String DUPLICATE_REGISTRATION = "You already have a policy for this product.";

    private final PolicyRepository policyRepository;
    private final InsuranceProductRepository productRepository;
    private final CustomerRepository customerRepository;
    private final PremiumInstallmentRepository installmentRepository;
    private final Clock policyRegistrationClock;

    @Override
    public List<PolicyResponse> getPolicies(UUID customerId) {
        return policyRepository.findAllForDashboard(customerId).stream()
                .map(policy -> {
                    InsuranceProduct product = policy.getProduct();
                    return new PolicyResponse(policy.getPolicyNumber(), product.getPolicyName(), product.getPolicyType(),
                            product.getTermMonths(), policy.getStartDate(), policy.getMaturityDate(),
                            policy.getPremiumFrequency(), policy.getPremiumAmount(), policy.getSumInsured(),
                            policy.getPolicyStatus());
                })
                .toList();
    }

    @Override
    public List<AvailableInsuranceProductResponse> getAvailableProducts(UUID customerId) {
        return productRepository.findAvailableForCustomer(customerId).stream()
                .map(product -> new AvailableInsuranceProductResponse(product.getProductId(), product.getProductCode(),
                        product.getPolicyName(), product.getPolicyType(), product.getTermMonths(), product.getSumInsured(),
                        product.getPremiumFrequency(), product.getPremiumAmount()))
                .toList();
    }

    @Override
    @Transactional
    public PolicyRegistrationResponse registerPolicy(UUID customerId, PolicyRequest request) {
        Instant now = policyRegistrationClock.instant();
        LocalDate today = now.atZone(policyRegistrationClock.getZone()).toLocalDate();
        LocalDate startDate = request.startDate();
        if (startDate.isBefore(today)) {
            throw new BadRequestException("Start date cannot be in the past.");
        }

        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new PolicyRegistrationException(HttpStatus.NOT_FOUND, "Customer not found."));
        if (!"ACTIVE".equals(customer.getCustomerStatus())) {
            throw new PolicyRegistrationException(HttpStatus.FORBIDDEN, "Customer account is inactive.");
        }
        if (customer.getDateOfBirth().isAfter(today)) {
            throw new BadRequestException("Customer date of birth cannot be in the future.");
        }

        InsuranceProduct product = productRepository.findById(request.productId())
                .orElseThrow(() -> new PolicyRegistrationException(HttpStatus.NOT_FOUND, "Insurance product not found."));
        if (!product.isActive()) {
            throw new PolicyRegistrationException(HttpStatus.CONFLICT, "Insurance product is inactive.");
        }
        if (product.getTermMonths() <= 0 || product.getPremiumAmount().signum() <= 0
                || product.getSumInsured().signum() <= 0) {
            throw new BadRequestException("Product term, premium amount, and sum insured must be positive.");
        }
        int age = Period.between(customer.getDateOfBirth(), startDate).getYears();
        if (age < product.getMinEntryAge() || age > product.getMaxEntryAge()) {
            throw new BadRequestException("Customer does not meet the product's entry-age limits on the start date.");
        }

        int monthsPerInstallment = switch (product.getPremiumFrequency()) {
            case "MONTHLY" -> 1;
            case "QUARTERLY" -> 3;
            case "HALF_YEARLY" -> 6;
            case "YEARLY" -> 12;
            default -> throw new BadRequestException("Product premium frequency is invalid.");
        };
        if (product.getTermMonths() % monthsPerInstallment != 0) {
            throw new BadRequestException("Product term and premium frequency must yield a whole number of installments.");
        }
        if (policyRepository.existsByCustomer_CustomerIdAndProduct_ProductId(customerId, product.getProductId())) {
            throw new PolicyRegistrationException(HttpStatus.CONFLICT, DUPLICATE_REGISTRATION);
        }

        int installmentCount = product.getTermMonths() / monthsPerInstallment;
        var totalPremium = product.getPremiumAmount().multiply(BigDecimal.valueOf(installmentCount));
        if (totalPremium.precision() > 19) {
            throw new BadRequestException("Total premium payable exceeds the supported amount.");
        }

        Policy policy = new Policy();
        policy.setCustomer(customer);
        policy.setProduct(product);
        policy.setPolicyNumber(nextPolicyNumber(today.getYear()));
        policy.setStartDate(startDate);
        policy.setPremiumFrequency(product.getPremiumFrequency());
        policy.setPremiumAmount(product.getPremiumAmount());
        policy.setSumInsured(product.getSumInsured());
        policy.setTotalPremiumPayable(totalPremium);
        policy.setPolicyStatus("ACTIVE");
        policy.setCreatedAt(now);

        List<PremiumInstallment> installments;
        try {
            policy.setMaturityDate(startDate.plusMonths(product.getTermMonths()).minusDays(1));
            installments = buildInstallments(policy, installmentCount, monthsPerInstallment);
        } catch (DateTimeException exception) {
            throw new BadRequestException("Start date and product term produce dates outside the supported range.");
        }

        savePolicyWithInstallments(policy, installments);
        return new PolicyRegistrationResponse(policy.getPolicyId(), policy.getPolicyNumber(), product.getPolicyName(),
                startDate, policy.getMaturityDate(), policy.getPremiumFrequency(), policy.getPremiumAmount(),
                policy.getTotalPremiumPayable(), installmentCount, "Policy registered successfully.");
    }

    private String nextPolicyNumber(int year) {
        String prefix = "HDP-" + year + "-";
        BigInteger sequence = policyRepository.findMaxPolicySequence(prefix + "%", "^" + prefix + "([0-9]+)$")
                .toBigIntegerExact().add(BigInteger.ONE);
        return String.format(Locale.ROOT, "%s%04d", prefix, sequence);
    }

    private List<PremiumInstallment> buildInstallments(Policy policy, int count, int monthsPerInstallment) {
        List<PremiumInstallment> installments = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            LocalDate dueDate = policy.getStartDate().plusMonths((long) index * monthsPerInstallment);
            var installment = new PremiumInstallment();
            installment.setPolicy(policy);
            installment.setInstallmentNumber(index + 1);
            installment.setDueDate(dueDate);
            installment.setGracePeriodEndDate(dueDate.plusMonths(1));
            installment.setScheduledAmount(policy.getPremiumAmount());
            installment.setPaidAmount(BigDecimal.ZERO);
            installment.setPaymentStatus("PENDING");
            installments.add(installment);
        }
        return installments;
    }

    private void savePolicyWithInstallments(Policy policy, List<PremiumInstallment> installments) {
        try {
            policyRepository.saveAndFlush(policy);
            installmentRepository.saveAllAndFlush(installments);
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation) {
                if ("uq_customer_policy_customer_product".equals(violation.getConstraintName())) {
                    throw new PolicyRegistrationException(HttpStatus.CONFLICT, DUPLICATE_REGISTRATION);
                }
                if ("customer_policy_policy_number_key".equals(violation.getConstraintName())) {
                    throw new PolicyRegistrationException(HttpStatus.CONFLICT,
                            "Policy number was allocated by another request. Retry registration.");
                }
            }
            throw exception;
        }
    }
}
