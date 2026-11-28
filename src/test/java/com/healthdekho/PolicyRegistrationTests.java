package com.healthdekho;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.entity.PremiumInstallment;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.repository.InsuranceProductRepository;
import com.healthdekho.repository.PremiumInstallmentRepository;
import com.healthdekho.security.JwtService;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PolicyRegistrationTests {

    private static final LocalDate REGISTRATION_DATE = LocalDate.of(2026, 12, 28);
    private static final LocalDate START_DATE = LocalDate.of(2027, 1, 31);
    private static final BigDecimal PREMIUM = new BigDecimal("100.25");
    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private Clock policyRegistrationClock;

    @MockitoSpyBean
    private InsuranceProductRepository productRepository;

    @MockitoSpyBean
    private PremiumInstallmentRepository installmentRepository;

    @Value("${JWT_SECRET}")
    private String encodedSigningKey;

    @BeforeEach
    void setRegistrationClock() {
        useRegistrationDate(REGISTRATION_DATE);
    }

    @Test
    void registersActivePolicyAndPersistsTheCompletePendingSchedule() throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var product = saveProduct("MONTHLY", 3, true, 18, 65);

        JsonNode result = body(register(customer, product.getProductId(), START_DATE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.policyName").value(product.getPolicyName()))
                .andExpect(jsonPath("$.startDate").value("2027-01-31"))
                .andExpect(jsonPath("$.maturityDate").value("2027-04-29"))
                .andExpect(jsonPath("$.premiumFrequency").value("MONTHLY"))
                .andExpect(jsonPath("$.premiumAmount").value(100.25))
                .andExpect(jsonPath("$.totalPremiumPayable").value(300.75))
                .andExpect(jsonPath("$.installmentCount").value(3))
                .andExpect(jsonPath("$.message").value("Policy registered successfully.")));
        UUID policyId = UUID.fromString(result.path("policyId").asText());
        assertThat(jdbc.queryForMap("SELECT * FROM customer_policy WHERE policy_id = ?", policyId))
                .containsEntry("customer_id", customer.getCustomerId())
                .containsEntry("product_id", product.getProductId())
                .containsEntry("status", "ACTIVE")
                .containsEntry("sum_insured", product.getSumInsured());
        assertThat(installments(policyId)).containsExactly(
                installment(1, "2027-01-31", "2027-02-28"),
                installment(2, "2027-02-28", "2027-03-28"),
                installment(3, "2027-03-31", "2027-04-30"));
    }

    @Test
    void registersUsingTheProductIdReturnedByTheAvailableCatalog() throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var product = saveProduct("MONTHLY", 3, true, 18, 65);
        var catalog = body(mvc.perform(get("/api/products/available")
                .header(HttpHeaders.AUTHORIZATION, bearer(customer))).andExpect(status().isOk()));
        var row = catalog.valueStream()
                .filter(item -> product.getProductCode().equals(item.path("productCode").asText()))
                .findFirst().orElseThrow();
        UUID catalogProductId = UUID.fromString(row.path("productId").asText());
        assertThat(catalogProductId).isEqualTo(product.getProductId());

        var result = body(register(customer, catalogProductId, START_DATE).andExpect(status().isCreated()));
        assertThat(jdbc.queryForObject("SELECT product_id FROM customer_policy WHERE policy_id = ?", UUID.class,
                UUID.fromString(result.path("policyId").asText()))).isEqualTo(catalogProductId);
    }

    @Test
    void registrationDateAndNumberYearRollOverAtKolkataMidnight() throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var firstProduct = saveProduct("MONTHLY", 1, true, 18, 65);
        var secondProduct = saveProduct("MONTHLY", 1, true, 18, 65);
        LocalDate lastDay = LocalDate.of(2026, 12, 31);
        Instant kolkataMidnight = Instant.parse("2026-12-31T18:30:00Z");

        when(policyRegistrationClock.instant()).thenReturn(kolkataMidnight.minusSeconds(1));
        register(customer, firstProduct.getProductId(), lastDay)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.policyNumber", startsWith("HDP-2026-")));

        when(policyRegistrationClock.instant()).thenReturn(kolkataMidnight);
        assertError(register(customer, secondProduct.getProductId(), lastDay), 400, "Start date cannot be in the past.");
        register(customer, secondProduct.getProductId(), lastDay.plusDays(1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.policyNumber", startsWith("HDP-2027-")));
    }

    @ParameterizedTest
    @CsvSource({"MONTHLY,3,1,3,300.75", "QUARTERLY,6,3,2,200.50",
            "HALF_YEARLY,18,6,3,300.75", "YEARLY,24,12,2,200.50"})
    void calculatesPremiumAndSchedulesForEveryFrequency(String frequency, int term, int monthsPerInstallment,
            int expectedCount, BigDecimal total) throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var product = saveProduct(frequency, term, true, 18, 65);

        JsonNode result = body(register(customer, product.getProductId(), REGISTRATION_DATE)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.installmentCount").value(expectedCount)));
        assertThat(result.path("totalPremiumPayable").decimalValue()).isEqualByComparingTo(total);
        List<InstallmentRow> rows = installments(UUID.fromString(result.path("policyId").asText()));
        assertThat(rows).hasSize(expectedCount);
        for (int index = 0; index < expectedCount; index++) {
            LocalDate due = REGISTRATION_DATE.plusMonths((long) index * monthsPerInstallment);
            assertThat(rows.get(index)).isEqualTo(installment(index + 1, due.toString(), due.plusMonths(1).toString()));
        }
    }

    @Test
    void usesRegistrationYearIncrementsNumericallyAndResetsForTheNextYear() throws Exception {
        useRegistrationDate(LocalDate.of(2160, 12, 28));
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var firstProduct = saveProduct("MONTHLY", 12, true, 0, 250);
        var secondProduct = saveProduct("MONTHLY", 12, true, 0, 250);
        var thirdProduct = saveProduct("MONTHLY", 12, true, 0, 250);
        LocalDate futureStart = LocalDate.of(2161, 1, 5);

        JsonNode first = body(register(customer, firstProduct.getProductId(), futureStart)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.policyNumber").value("HDP-2160-0001")));
        jdbc.update("UPDATE customer_policy SET policy_number = ? WHERE policy_id = ?", "HDP-2160-9999",
                UUID.fromString(first.path("policyId").asText()));
        register(customer, secondProduct.getProductId(), futureStart)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.policyNumber").value("HDP-2160-10000"));
        useRegistrationDate(LocalDate.of(2161, 1, 1));
        register(customer, thirdProduct.getProductId(), futureStart)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.policyNumber").value("HDP-2161-0001"));
    }

    @ParameterizedTest
    @CsvSource({"30,65,201", "18,30,201", "31,65,400", "18,29,400"})
    void appliesInclusiveAgeLimitsOnTheSelectedStartDate(int minAge, int maxAge, int expectedStatus) throws Exception {
        var customer = saveCustomer(LocalDate.of(1997, 1, 31), "ACTIVE");
        var product = saveProduct("MONTHLY", 12, true, minAge, maxAge);

        register(customer, product.getProductId(), START_DATE).andExpect(status().is(expectedStatus));
    }

    @Test
    void rejectsFutureCustomerDob() throws Exception {
        useRegistrationDate(LocalDate.of(2000, 1, 1));
        var customer = saveCustomer(LocalDate.of(2001, 1, 1), "ACTIVE");
        var product = saveProduct("MONTHLY", 12, true, 0, 65);

        assertError(register(customer, product.getProductId(), LocalDate.of(2002, 1, 1)), 400,
                "Customer date of birth cannot be in the future.");
    }

    @Test
    void rejectsPastStartDate() throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var product = saveProduct("MONTHLY", 12, true, 18, 65);

        assertError(register(customer, product.getProductId(), REGISTRATION_DATE.minusDays(1)), 400,
                "Start date cannot be in the past.");
    }

    @Test
    void rejectsMissingAndInactiveProducts() throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var inactive = saveProduct("MONTHLY", 12, false, 18, 65);

        assertError(register(customer, UUID.randomUUID(), START_DATE), 404, "Insurance product not found.");
        assertError(register(customer, inactive.getProductId(), START_DATE), 409, "Insurance product is inactive.");
    }

    @Test
    void rejectsInactiveAndDeletedCustomersWithPostSpecificErrors() throws Exception {
        var inactive = saveCustomer(LocalDate.of(1995, 5, 15), "INACTIVE");
        var deleted = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        customerRepository.delete(deleted);
        customerRepository.flush();
        UUID productId = saveProduct("MONTHLY", 12, true, 18, 65).getProductId();

        assertError(register(inactive, productId, START_DATE), 403, "Customer account is inactive.");
        assertError(register(deleted, productId, START_DATE), 404, "Customer not found.");
        mvc.perform(get("/api/policies").header(HttpHeaders.AUTHORIZATION, bearer(inactive)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/policies").header(HttpHeaders.AUTHORIZATION, bearer(deleted)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsDuplicateRegistrationForTheSameProductEvenWithADifferentStartDate() throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var product = saveProduct("MONTHLY", 12, true, 18, 65);

        register(customer, product.getProductId(), START_DATE).andExpect(status().isCreated());
        assertError(register(customer, product.getProductId(), START_DATE.plusDays(1)), 409,
                "You already have a policy for this product.");
        assertThat(policyCount(customer)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"term", "premium", "sumInsured"})
    void rejectsInvalidCatalogTermOrFinancialValues(String field) throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var product = saveProduct("MONTHLY", 12, true, 18, 65);
        // PostgreSQL also rejects nonpositive catalog amounts. Supply a detached value for service validation.
        entityManager.detach(product);
        switch (field) {
            case "term" -> product.setTermMonths(0);
            case "premium" -> product.setPremiumAmount(BigDecimal.ZERO);
            case "sumInsured" -> product.setSumInsured(BigDecimal.valueOf(-1));
            default -> throw new AssertionError(field);
        }
        doReturn(Optional.of(product)).when(productRepository).findById(product.getProductId());

        assertError(register(customer, product.getProductId(), START_DATE), 400,
                "Product term, premium amount, and sum insured must be positive.");
    }

    @Test
    void rejectsInvalidFrequencyAndFractionalInstallments() throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var invalidFrequency = saveProduct("WEEKLY", 12, true, 18, 65);
        var fractional = saveProduct("QUARTERLY", 5, true, 18, 65);

        assertError(register(customer, invalidFrequency.getProductId(), START_DATE), 400,
                "Product premium frequency is invalid.");
        assertError(register(customer, fractional.getProductId(), START_DATE), 400,
                "Product term and premium frequency must yield a whole number of installments.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"productId", "startDate"})
    void rejectsMissingAndMalformedFields(String field) throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        ObjectNode missing = request(UUID.randomUUID(), START_DATE);
        missing.remove(field);
        String requiredMessage = field.equals("productId") ? "Product ID is required." : "Start date is required.";

        assertError(postJson(bearer(customer), missing), 400, requiredMessage);
        assertError(postJson(bearer(customer), request(UUID.randomUUID(), START_DATE).put(field, "malformed")), 400,
                "Provide a valid JSON body with a UUID productId and ISO startDate.");
    }

    @Test
    void rejectsMissingInvalidAndExpiredJwt() throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        ObjectNode request = request(UUID.randomUUID(), START_DATE);
        var claims = new JWTClaimsSet.Builder().subject(customer.getCustomerId().toString())
                .expirationTime(Date.from(Instant.now().minusSeconds(1))).build();
        var expired = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        expired.sign(new MACSigner(Base64.getDecoder().decode(encodedSigningKey)));

        assertError(mvc.perform(post("/api/policies").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsBytes(request))), 401, "A valid Bearer token is required.");
        assertError(postJson("Bearer invalid", request)
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer")), 401,
                "A valid Bearer token is required.");
        assertError(postJson("Bearer " + expired.serialize(), request), 401, "A valid Bearer token is required.");
    }

    @Test
    void ignoresSpoofedCustomerIdentityAndFinancialInputs() throws Exception {
        var owner = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var other = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var product = saveProduct("MONTHLY", 12, true, 18, 65);
        ObjectNode request = request(product.getProductId(), START_DATE)
                .put("customerId", other.getCustomerId().toString())
                .put("premiumAmount", 1)
                .put("sumInsured", 1);

        mvc.perform(post("/api/policies").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .header("X-Customer-Id", other.getCustomerId().toString())
                        .param("customerId", other.getCustomerId().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsBytes(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.premiumAmount").value(100.25));
        assertThat(policyCount(owner)).isEqualTo(1);
        assertThat(policyCount(other)).isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rollsBackPolicyAndInstallmentsWhenAnInstallmentInsertFails() throws Exception {
        var customer = saveCustomer(LocalDate.of(1995, 5, 15), "ACTIVE");
        var product = saveProduct("MONTHLY", 3, true, 18, 65);
        var attemptedPolicyId = new AtomicReference<UUID>();
        try {
            doAnswer(invocation -> {
                List<PremiumInstallment> rows = invocation.getArgument(0);
                PremiumInstallment first = rows.getFirst();
                attemptedPolicyId.set(first.getPolicy().getPolicyId());
                entityManager.persist(first);
                entityManager.flush();

                PremiumInstallment second = rows.get(1);
                second.setInstallmentNumber(first.getInstallmentNumber());
                entityManager.persist(second);
                entityManager.flush();
                return rows;
            }).when(installmentRepository).saveAllAndFlush(anyList());

            assertError(register(customer, product.getProductId(), START_DATE), 500,
                    "Policy registration could not be completed.");
            assertThat(attemptedPolicyId.get()).isNotNull();
            assertThat(policyCount(customer)).isZero();
            assertThat(installments(attemptedPolicyId.get())).isEmpty();
        } finally {
            jdbc.update("""
                    DELETE FROM premium_installment WHERE policy_id IN
                    (SELECT policy_id FROM customer_policy WHERE customer_id = ?)
                    """, customer.getCustomerId());
            jdbc.update("DELETE FROM customer_policy WHERE customer_id = ?", customer.getCustomerId());
            productRepository.deleteById(product.getProductId());
            customerRepository.deleteById(customer.getCustomerId());
        }
    }

    private void useRegistrationDate(LocalDate date) {
        when(policyRegistrationClock.getZone()).thenReturn(KOLKATA);
        when(policyRegistrationClock.instant()).thenReturn(date.atTime(12, 0).toInstant(ZoneOffset.UTC));
    }

    private List<InstallmentRow> installments(UUID policyId) {
        return jdbc.query("""
                SELECT installment_number, due_date, grace_period_end_date, scheduled_amount, paid_amount, payment_status
                FROM premium_installment WHERE policy_id = ? ORDER BY installment_number
                """, (row, index) -> new InstallmentRow(row.getInt("installment_number"),
                row.getObject("due_date", LocalDate.class), row.getObject("grace_period_end_date", LocalDate.class),
                row.getBigDecimal("scheduled_amount"), row.getBigDecimal("paid_amount"), row.getString("payment_status")),
                policyId);
    }

    private InstallmentRow installment(int number, String dueDate, String gracePeriodEndDate) {
        return new InstallmentRow(number, LocalDate.parse(dueDate), LocalDate.parse(gracePeriodEndDate), PREMIUM,
                new BigDecimal("0.00"), "PENDING");
    }

    private long policyCount(Customer customer) {
        return jdbc.queryForObject("SELECT count(*) FROM customer_policy WHERE customer_id = ?", Long.class,
                customer.getCustomerId());
    }

    private void assertError(ResultActions result, int expectedStatus, String message) throws Exception {
        result.andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.error").isString())
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(jsonPath("$.trace").doesNotHaveJsonPath());
    }

    private JsonNode body(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private ResultActions register(Customer customer, UUID productId, LocalDate date) throws Exception {
        return postJson(bearer(customer), request(productId, date));
    }

    private ResultActions postJson(String authorization, ObjectNode request) throws Exception {
        return mvc.perform(post("/api/policies").header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsBytes(request)));
    }

    private String bearer(Customer customer) {
        return "Bearer " + jwtService.generateAccessToken(customer.getCustomerId(), customer.getEmail());
    }

    private ObjectNode request(UUID productId, LocalDate date) {
        return objectMapper.createObjectNode().put("productId", productId.toString()).put("startDate", date.toString());
    }

    private Customer saveCustomer(LocalDate dob, String customerStatus) {
        var customer = new Customer();
        customer.setEmail(UUID.randomUUID() + "@example.com");
        customer.setFullName("Policy Registration Test Customer");
        customer.setPasswordHash("unused-in-policy-registration-test");
        customer.setDateOfBirth(dob);
        customer.setCustomerStatus(customerStatus);
        customer.setCreatedAt(Instant.now());
        customer.setUpdatedAt(customer.getCreatedAt());
        return customerRepository.saveAndFlush(customer);
    }

    private InsuranceProduct saveProduct(String frequency, int termMonths, boolean active, int minAge, int maxAge) {
        var product = new InsuranceProduct();
        product.setProductCode(UUID.randomUUID().toString());
        product.setPolicyName("Policy Registration Test Product");
        product.setPolicyType("HEALTH");
        product.setTermMonths(termMonths);
        product.setPremiumFrequency(frequency);
        product.setPremiumAmount(PREMIUM);
        product.setSumInsured(new BigDecimal("500000.00"));
        product.setMinEntryAge(minAge);
        product.setMaxEntryAge(maxAge);
        product.setActive(active);
        return productRepository.saveAndFlush(product);
    }

    private record InstallmentRow(int number, LocalDate dueDate, LocalDate gracePeriodEndDate,
            BigDecimal scheduledAmount, BigDecimal paidAmount, String paymentStatus) {
    }
}
