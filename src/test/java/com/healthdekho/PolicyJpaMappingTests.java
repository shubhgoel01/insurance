package com.healthdekho;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.entity.Policy;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.repository.InsuranceProductRepository;
import com.healthdekho.repository.PolicyRepository;

import jakarta.persistence.EntityManager;

@SpringBootTest
@Transactional
class PolicyJpaMappingTests {

    @Autowired
    private InsuranceProductRepository productRepository;

    @Autowired
    private PolicyRepository policyRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void insuranceProductRoundTripsThroughExistingCatalogColumns() {
        InsuranceProduct product = saveProduct();
        UUID productId = product.getProductId();
        assertThat(productId).isNotNull();

        assertThat(jdbc.queryForMap("SELECT * FROM insurance_product WHERE product_id = ?", productId))
                .containsEntry("product_id", productId)
                .containsEntry("product_code", product.getProductCode())
                .containsEntry("policy_name", product.getPolicyName())
                .containsEntry("policy_type", product.getPolicyType())
                .containsEntry("term_months", product.getTermMonths())
                .containsEntry("premium_frequency", product.getPremiumFrequency())
                .containsEntry("premium_amount", product.getPremiumAmount())
                .containsEntry("sum_insured", product.getSumInsured())
                .containsEntry("min_entry_age", product.getMinEntryAge())
                .containsEntry("max_entry_age", product.getMaxEntryAge())
                .containsEntry("active", product.isActive());

        entityManager.clear();
        assertThat(productRepository.findById(productId).orElseThrow())
                .usingRecursiveComparison().isEqualTo(product);
    }

    @Test
    void policyRoundTripsThroughExistingColumnsAndLoadsBothForeignKeyRelationships() {
        Customer customer = saveCustomer();
        InsuranceProduct product = saveProduct();
        Policy policy = new Policy();
        policy.setPolicyNumber(UUID.randomUUID().toString());
        policy.setCustomer(customer);
        policy.setProduct(product);
        policy.setStartDate(LocalDate.of(2026, 12, 1));
        policy.setMaturityDate(LocalDate.of(2027, 11, 30));
        policy.setPremiumFrequency("QUARTERLY");
        policy.setPremiumAmount(new BigDecimal("975.15"));
        policy.setSumInsured(new BigDecimal("400000.00"));
        policy.setTotalPremiumPayable(new BigDecimal("3900.60"));
        policy.setPolicyStatus("ACTIVE");
        policy.setCreatedAt(Instant.parse("2026-11-24T15:30:00Z"));
        UUID policyId = policyRepository.saveAndFlush(policy).getPolicyId();
        assertThat(policyId).isNotNull();

        assertThat(jdbc.queryForMap("SELECT * FROM customer_policy WHERE policy_id = ?", policyId))
                .containsEntry("policy_id", policyId)
                .containsEntry("policy_number", policy.getPolicyNumber())
                .containsEntry("customer_id", customer.getCustomerId())
                .containsEntry("product_id", product.getProductId())
                .containsEntry("start_date", java.sql.Date.valueOf(policy.getStartDate()))
                .containsEntry("maturity_date", java.sql.Date.valueOf(policy.getMaturityDate()))
                .containsEntry("premium_frequency", policy.getPremiumFrequency())
                .containsEntry("premium_amount", policy.getPremiumAmount())
                .containsEntry("sum_insured", policy.getSumInsured())
                .containsEntry("total_premium_payable", policy.getTotalPremiumPayable())
                .containsEntry("status", policy.getPolicyStatus())
                .containsEntry("created_at", java.sql.Timestamp.from(policy.getCreatedAt()));

        entityManager.clear();
        Policy loaded = policyRepository.findById(policyId).orElseThrow();
        var persistence = entityManager.getEntityManagerFactory().getPersistenceUnitUtil();
        assertThat(persistence.isLoaded(loaded, "customer")).isFalse();
        assertThat(persistence.isLoaded(loaded, "product")).isFalse();
        assertThat(loaded).usingRecursiveComparison().ignoringFields("customer", "product").isEqualTo(policy);
        assertThat(loaded.getCustomer().getCustomerId()).isEqualTo(customer.getCustomerId());
        assertThat(loaded.getCustomer().getEmail()).isEqualTo(customer.getEmail());
        assertThat(loaded.getProduct().getProductId()).isEqualTo(product.getProductId());
        assertThat(loaded.getProduct().getProductCode()).isEqualTo(product.getProductCode());
    }

    private Customer saveCustomer() {
        Customer customer = new Customer();
        customer.setEmail(UUID.randomUUID() + "@example.com");
        customer.setFullName("Mapping Test Customer");
        customer.setPasswordHash("unused-in-mapping-test");
        customer.setDateOfBirth(LocalDate.of(1995, 5, 15));
        customer.setCustomerStatus("ACTIVE");
        customer.setCreatedAt(Instant.now());
        customer.setUpdatedAt(customer.getCreatedAt());
        return customerRepository.saveAndFlush(customer);
    }

    private InsuranceProduct saveProduct() {
        InsuranceProduct product = new InsuranceProduct();
        product.setProductCode(UUID.randomUUID().toString());
        product.setPolicyName("Mapping Test Product");
        product.setPolicyType("HEALTH");
        product.setTermMonths(24);
        product.setPremiumFrequency("MONTHLY");
        product.setPremiumAmount(new BigDecimal("850.25"));
        product.setSumInsured(new BigDecimal("750000.00"));
        product.setMinEntryAge(18);
        product.setMaxEntryAge(65);
        product.setActive(true);
        return productRepository.saveAndFlush(product);
    }
}
