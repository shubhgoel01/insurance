package com.healthdekho.service.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import com.healthdekho.dto.request.RecommendationInputRequest;
import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.entity.Policy;
import com.healthdekho.service.recommendation.RecommendationPreparation.Product;

import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolationException;

@SpringBootTest
@Transactional
class RecommendationInputIntegrationTests {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private RecommendationInputService service;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void returnsOnlyActiveProductsWithoutARegistrationForTheAuthenticatedCustomer() {
        var customer = saveCustomer();
        var available = saveProduct(true);
        var registeredByOther = saveProduct(true);
        var registeredByCustomer = saveProduct(true);
        var inactive = saveProduct(false);
        savePolicy(saveCustomer(), registeredByOther);
        savePolicy(customer, registeredByCustomer);
        entityManager.flush();
        entityManager.clear();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(customer.getCustomerId(), null, List.of()));
        SecurityContextHolder.setContext(context);

        String goals = "Cover household expenses\n".repeat(240);
        var prepared = service.prepare(new RecommendationInputRequest(null, goals, 48, "Custom type"));

        assertThat(prepared.calculatedAge()).isPositive();
        assertThat(prepared.insuranceGoals()).isEqualTo(goals);
        assertThat(prepared.eligibleProducts()).extracting(Product::productId)
                .contains(available.getProductId(), registeredByOther.getProductId())
                .doesNotContain(registeredByCustomer.getProductId(), inactive.getProductId());
        assertThat(prepared.eligibleProducts()).extracting(Product::productCode).isSorted();
    }

    @ParameterizedTest
    @MethodSource("invalidPreferences")
    void rejectsInvalidPreferenceValues(RecommendationInputRequest request) {
        assertThatThrownBy(() -> service.prepare(request)).isInstanceOf(ConstraintViolationException.class);
    }

    static Stream<RecommendationInputRequest> invalidPreferences() {
        return Stream.of(new RecommendationInputRequest(null, "goal" + (char) 0, null, null),
                new RecommendationInputRequest(null, null, 0, null),
                new RecommendationInputRequest(null, null, -12, null),
                new RecommendationInputRequest(null, null, null, "type" + (char) 0));
    }

    private Customer saveCustomer() {
        var customer = new Customer();
        customer.setFullName("Recommendation Test Customer");
        customer.setEmail(UUID.randomUUID() + "@example.com");
        customer.setPasswordHash("unused-in-test");
        customer.setDateOfBirth(LocalDate.of(2000, 1, 1));
        customer.setCustomerStatus("ACTIVE");
        customer.setCreatedAt(Instant.now());
        customer.setUpdatedAt(customer.getCreatedAt());
        entityManager.persist(customer);
        return customer;
    }

    private InsuranceProduct saveProduct(boolean active) {
        var product = new InsuranceProduct();
        product.setProductCode(UUID.randomUUID().toString());
        product.setPolicyName("Recommendation Test Product");
        product.setPolicyType("HEALTH");
        product.setTermMonths(12);
        product.setPremiumFrequency("MONTHLY");
        product.setPremiumAmount(new BigDecimal("100.00"));
        product.setSumInsured(new BigDecimal("10000.00"));
        product.setMinEntryAge(60);
        product.setMaxEntryAge(75);
        product.setActive(active);
        entityManager.persist(product);
        return product;
    }

    private void savePolicy(Customer customer, InsuranceProduct product) {
        var policy = new Policy();
        policy.setCustomer(customer);
        policy.setProduct(product);
        policy.setPolicyNumber(UUID.randomUUID().toString());
        policy.setStartDate(LocalDate.of(2025, 1, 1));
        policy.setMaturityDate(LocalDate.of(2025, 12, 31));
        policy.setPremiumFrequency(product.getPremiumFrequency());
        policy.setPremiumAmount(product.getPremiumAmount());
        policy.setSumInsured(product.getSumInsured());
        policy.setTotalPremiumPayable(new BigDecimal("1200.00"));
        policy.setPolicyStatus("EXPIRED");
        policy.setCreatedAt(Instant.now());
        entityManager.persist(policy);
    }
}
