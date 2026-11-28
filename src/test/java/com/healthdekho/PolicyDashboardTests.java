package com.healthdekho;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.entity.Policy;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.repository.InsuranceProductRepository;
import com.healthdekho.repository.PolicyRepository;
import com.healthdekho.security.JwtService;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PolicyDashboardTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private InsuranceProductRepository productRepository;

    @Autowired
    private PolicyRepository policyRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private Clock policyRegistrationClock;

    @Test
    void policyRegistrationClockUsesKolkata() {
        assertThat(policyRegistrationClock.getZone()).isEqualTo(ZoneId.of("Asia/Kolkata"));
    }

    @Test
    void profileReturnsOnlyTheJwtSubjectsFields() throws Exception {
        Customer customer = saveCustomer();
        customer.setPhone("9876543210");
        Customer other = saveCustomer();
        entityManager.clear();
        String token = jwtService.generateAccessToken(customer.getCustomerId(), other.getEmail());

        mvc.perform(get("/api/customers/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("X-Customer-Id", other.getCustomerId().toString())
                        .param("customerId", other.getCustomerId().toString()))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"fullName":"Dashboard Test Customer","dateOfBirth":"1995-05-15",
                         "email":"%s","phone":"9876543210"}
                        """.formatted(customer.getEmail()), JsonCompareMode.STRICT));

        mvc.perform(get("/api/customers/me").header(HttpHeaders.AUTHORIZATION, bearer(other)))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"fullName":"Dashboard Test Customer","dateOfBirth":"1995-05-15","email":"%s","phone":null}
                        """.formatted(other.getEmail()), JsonCompareMode.STRICT));
    }

    @Test
    void profileRejectsInactiveAndMissingCustomersAndNonGetMethods() throws Exception {
        Customer active = saveCustomer();
        Customer inactive = saveCustomer();
        inactive.setCustomerStatus("INACTIVE");
        customerRepository.flush();
        String missing = "Bearer " + jwtService.generateAccessToken(UUID.randomUUID(), active.getEmail());

        for (String authorization : new String[]{bearer(inactive), missing}) {
            mvc.perform(get("/api/customers/me").header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpect(content().string(""));
        }
        mvc.perform(post("/api/customers/me").header(HttpHeaders.AUTHORIZATION, bearer(active)))
                .andExpect(status().isForbidden());
    }

    @Test
    void myPoliciesUsesTheAuthenticatedOwnerAndLinkedProductMetadata() throws Exception {
        Customer customer = saveCustomer();
        Customer otherCustomer = saveCustomer();
        InsuranceProduct product = saveProduct(false);
        Policy ownPolicy = savePolicy(customer, product, "EXPIRED");
        savePolicy(otherCustomer, product, "ACTIVE");
        entityManager.clear();

        mvc.perform(get("/api/policies")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer))
                        .header("X-Customer-Id", otherCustomer.getCustomerId().toString())
                        .param("customerId", otherCustomer.getCustomerId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].policyNumber").value(ownPolicy.getPolicyNumber()))
                .andExpect(jsonPath("$[0].policyName").value(product.getPolicyName()))
                .andExpect(jsonPath("$[0].policyType").value(product.getPolicyType()))
                .andExpect(jsonPath("$[0].termMonths").value(product.getTermMonths()))
                .andExpect(jsonPath("$[0].startDate").value("2026-01-01"))
                .andExpect(jsonPath("$[0].maturityDate").value("2027-12-31"))
                .andExpect(jsonPath("$[0].premiumFrequency").value("QUARTERLY"))
                .andExpect(jsonPath("$[0].premiumAmount").value(975.15))
                .andExpect(jsonPath("$[0].sumInsured").value(400000.0))
                .andExpect(jsonPath("$[0].policyStatus").value("EXPIRED"));
    }

    @Test
    void myPoliciesReturnsAnEmptyArrayWhenOnlyAnotherCustomerHasPolicies() throws Exception {
        Customer customer = saveCustomer();
        savePolicy(saveCustomer(), saveProduct(true), "ACTIVE");

        mvc.perform(get("/api/policies").header(HttpHeaders.AUTHORIZATION, bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void availableProductsExcludeInactiveProductsAndOnlyTheSignedInCustomersRegistrations() throws Exception {
        Customer customer = saveCustomer();
        Customer otherCustomer = saveCustomer();
        InsuranceProduct available = saveProduct(true);
        InsuranceProduct registeredByOther = saveProduct(true);
        InsuranceProduct registeredByCustomer = saveProduct(true);
        InsuranceProduct inactive = saveProduct(false);
        savePolicy(otherCustomer, registeredByOther, "ACTIVE");
        savePolicy(customer, registeredByCustomer, "EXPIRED");
        entityManager.clear();

        String availableRow = "$[?(@.productCode == '%s')]".formatted(available.getProductCode());
        mvc.perform(get("/api/products/available")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer))
                        .header("X-Customer-Id", otherCustomer.getCustomerId().toString())
                        .param("customerId", otherCustomer.getCustomerId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].productCode", hasItems(available.getProductCode(),
                        registeredByOther.getProductCode())))
                .andExpect(jsonPath("$[*].productCode", not(hasItem(registeredByCustomer.getProductCode()))))
                .andExpect(jsonPath("$[*].productCode", not(hasItem(inactive.getProductCode()))))
                .andExpect(jsonPath(availableRow + ".productId", contains(available.getProductId().toString())))
                .andExpect(jsonPath(availableRow + ".policyName", contains(available.getPolicyName())))
                .andExpect(jsonPath(availableRow + ".policyType", contains(available.getPolicyType())))
                .andExpect(jsonPath(availableRow + ".termMonths", contains(available.getTermMonths())))
                .andExpect(jsonPath(availableRow + ".sumInsured", contains(750000.0)))
                .andExpect(jsonPath(availableRow + ".premiumFrequency", contains("MONTHLY")))
                .andExpect(jsonPath(availableRow + ".premiumAmount", contains(850.25)));
    }

    @Test
    void availableProductsReturnsAnEmptyArrayWhenTheCustomerOwnsAllActiveProducts() throws Exception {
        Customer customer = saveCustomer();
        saveProduct(true);
        saveProduct(false);
        productRepository.findAll().stream()
                .filter(InsuranceProduct::isActive)
                .forEach(product -> savePolicy(customer, product, "ACTIVE"));

        mvc.perform(get("/api/products/available").header(HttpHeaders.AUTHORIZATION, bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/policies", "/api/products/available", "/api/customers/me"})
    void dashboardRoutesRejectMissingTokens(String route) throws Exception {
        mvc.perform(get(route))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/policies", "/api/products/available", "/api/customers/me"})
    void dashboardRoutesRejectInvalidTokens(String route) throws Exception {
        mvc.perform(get(route).header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aValidTokenDoesNotOpenUnmappedMethodsOrUnrelatedRoutes() throws Exception {
        String authorization = bearer(saveCustomer());

        mvc.perform(put("/api/policies").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/policies/other").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isForbidden());
    }

    private String bearer(Customer customer) {
        return "Bearer " + jwtService.generateAccessToken(customer.getCustomerId(), customer.getEmail());
    }

    private Customer saveCustomer() {
        Customer customer = new Customer();
        customer.setEmail(UUID.randomUUID() + "@example.com");
        customer.setFullName("Dashboard Test Customer");
        customer.setPasswordHash("unused-in-dashboard-test");
        customer.setDateOfBirth(LocalDate.of(1995, 5, 15));
        customer.setCustomerStatus("ACTIVE");
        customer.setCreatedAt(Instant.now());
        customer.setUpdatedAt(customer.getCreatedAt());
        return customerRepository.saveAndFlush(customer);
    }

    private InsuranceProduct saveProduct(boolean active) {
        InsuranceProduct product = new InsuranceProduct();
        product.setProductCode(UUID.randomUUID().toString());
        product.setPolicyName("Dashboard Test Product");
        product.setPolicyType("HEALTH");
        product.setTermMonths(24);
        product.setPremiumFrequency("MONTHLY");
        product.setPremiumAmount(new BigDecimal("850.25"));
        product.setSumInsured(new BigDecimal("750000.00"));
        // Customers in this fixture are below the entry age. FR-1 discovery still lists these products.
        product.setMinEntryAge(90);
        product.setMaxEntryAge(100);
        product.setActive(active);
        return productRepository.saveAndFlush(product);
    }

    private Policy savePolicy(Customer customer, InsuranceProduct product, String policyStatus) {
        Policy policy = new Policy();
        policy.setPolicyNumber(UUID.randomUUID().toString());
        policy.setCustomer(customer);
        policy.setProduct(product);
        policy.setStartDate(LocalDate.of(2026, 1, 1));
        policy.setMaturityDate(LocalDate.of(2027, 12, 31));
        policy.setPremiumFrequency("QUARTERLY");
        policy.setPremiumAmount(new BigDecimal("975.15"));
        policy.setSumInsured(new BigDecimal("400000.00"));
        policy.setTotalPremiumPayable(new BigDecimal("7801.20"));
        policy.setPolicyStatus(policyStatus);
        policy.setCreatedAt(Instant.now());
        return policyRepository.saveAndFlush(policy);
    }
}
