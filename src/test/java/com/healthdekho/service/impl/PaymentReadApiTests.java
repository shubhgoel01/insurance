package com.healthdekho.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.entity.Payment;
import com.healthdekho.entity.Policy;
import com.healthdekho.entity.PremiumInstallment;
import com.healthdekho.security.JwtService;
import com.healthdekho.service.PaymentService;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentReadApiTests {

    private static final String ROUTE = "/api/policies/by-number/{policyNumber}";
    private static final String CUSTOMER_HISTORY = "/api/payments/history";
    private static final LocalDate DUE_DATE = LocalDate.of(2026, 10, 26);
    private static final Instant KOLKATA_MIDNIGHT = Instant.parse("2026-11-26T18:30:00Z");
    private static final BigDecimal INSTALLMENT_AMOUNT = new BigDecimal("100.00");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PaymentService paymentService;

    @Value("${JWT_SECRET}")
    private String encodedSigningKey;

    @MockitoBean
    private PaymentBusinessTime businessTime;

    @BeforeEach
    void setBusinessTime() {
        useBusinessInstant(KOLKATA_MIDNIGHT);
    }

    @Test
    void policyDetailsUsePremiumPrincipalAndTheEntireEffectiveSchedule() throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        Policy policy = savePolicy(customer, "300.00");
        PremiumInstallment overdue = saveInstallment(policy, 1, DUE_DATE, "30.00");
        saveInstallment(policy, 2, DUE_DATE.plusMonths(1), "20.00");
        saveInstallment(policy, 3, DUE_DATE.plusMonths(2), "0.00");
        savePayment(overdue, UUID.randomUUID().toString(), "7.00", "7.00", KOLKATA_MIDNIGHT);
        flushFixtures();

        mvc.perform(get(ROUTE, " " + policy.getPolicyNumber() + " ")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId())))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "policyNumber": "%s",
                          "customerName": "Payment Read Customer",
                          "policyName": "Payment Read Product",
                          "termMonths": 3,
                          "startDate": "2026-10-26",
                          "maturityDate": "2027-01-25",
                          "totalPremiumPayable": 300.00,
                          "totalPremiumPaid": 50.00,
                          "totalRemainingPremiumAmount": 250.00,
                          "policyPaymentStatus": "OVERDUE"
                        }
                        """.formatted(policy.getPolicyNumber()), JsonCompareMode.STRICT));
    }

    @Test
    void scheduleUsesKolkataGraceBoundaryAndPreservesStoredBalancesAndStatuses() throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        Policy policy = savePolicy(customer, "300.00");
        saveInstallment(policy, 3, DUE_DATE.plusMonths(2), "0.00");
        PremiumInstallment partial = saveInstallment(policy, 1, DUE_DATE, "30.00");
        saveInstallment(policy, 2, DUE_DATE.plusMonths(1), "100.00");
        flushFixtures();
        String authorization = bearer(customer.getCustomerId());

        for (Instant instant : new Instant[]{KOLKATA_MIDNIGHT.minusSeconds(86_401), KOLKATA_MIDNIGHT.minusSeconds(1)}) {
            useBusinessInstant(instant);
            mvc.perform(get(ROUTE + "/installments", policy.getPolicyNumber())
                            .header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].paymentStatus").value("PARTIALLY_PAID"))
                    .andExpect(jsonPath("$[0].applicablePenalty").value(0));
        }

        useBusinessInstant(KOLKATA_MIDNIGHT);
        mvc.perform(get(ROUTE + "/installments", policy.getPolicyNumber()).header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          {"installmentNumber":1,"scheduledPremiumAmount":100.00,"dueDate":"2026-10-26",
                           "gracePeriodEndDate":"2026-11-26","paymentStatus":"OVERDUE","outstandingPremium":70.00,
                           "applicablePenalty":7.00},
                          {"installmentNumber":2,"scheduledPremiumAmount":100.00,"dueDate":"2026-11-26",
                           "gracePeriodEndDate":"2026-12-26","paymentStatus":"PAID","outstandingPremium":0.00,
                           "applicablePenalty":0.00},
                          {"installmentNumber":3,"scheduledPremiumAmount":100.00,"dueDate":"2026-12-26",
                           "gracePeriodEndDate":"2027-01-26","paymentStatus":"PENDING","outstandingPremium":100.00,
                           "applicablePenalty":0.00}
                        ]
                        """, JsonCompareMode.STRICT));
        flushFixtures();
        PremiumInstallment stored = entityManager.find(PremiumInstallment.class, partial.getInstallmentId());
        assertThat(stored.getPaymentStatus()).isEqualTo("PENDING");
        assertThat(stored.getPaidAmount()).isEqualByComparingTo("30.00");
    }

    @Test
    void scheduleRoundsOutstandingPrincipalPenaltyAndSuppressesItAfterAnyLatePayment() throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        Policy policy = savePolicy(customer, "300.00");
        var previouslyLate = saveInstallment(policy, 1, DUE_DATE, "89.95");
        var firstLate = saveInstallment(policy, 2, DUE_DATE, "89.95");
        saveInstallment(policy, 3, DUE_DATE, "100.00");
        savePayment(previouslyLate, UUID.randomUUID().toString(), "89.95", "0.00", KOLKATA_MIDNIGHT);
        savePayment(firstLate, UUID.randomUUID().toString(), "89.95", "0.00", KOLKATA_MIDNIGHT.minusSeconds(1));
        flushFixtures();

        mvc.perform(get(ROUTE + "/installments", policy.getPolicyNumber())
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].paymentStatus").value("OVERDUE"))
                .andExpect(jsonPath("$[0].applicablePenalty").value(0))
                .andExpect(jsonPath("$[1].outstandingPremium").value(10.05))
                .andExpect(jsonPath("$[1].applicablePenalty").value(1.01))
                .andExpect(jsonPath("$[2].paymentStatus").value("PAID"))
                .andExpect(jsonPath("$[2].applicablePenalty").value(0));

        flushFixtures();
        assertThat(entityManager.createQuery("""
                select count(payment) from Payment payment where payment.installment.policy.policyId = :policyId
                """, Long.class).setParameter("policyId", policy.getPolicyId()).getSingleResult()).isEqualTo(2L);
    }

    @Test
    void historyOrdersRowsByTimestampAndReferenceAndKeepsRepeatedPaymentsSeparate() throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        Policy policy = savePolicy(customer, "100.00");
        PremiumInstallment installment = saveInstallment(policy, 1, DUE_DATE, "53.75");
        String reference = UUID.randomUUID().toString();
        savePayment(installment, reference + "-B", "7.00", "7.00", KOLKATA_MIDNIGHT);
        savePayment(installment, reference + "-A", "34.75", "0.00", KOLKATA_MIDNIGHT);
        savePayment(installment, reference + "-C", "19.00", "0.00", KOLKATA_MIDNIGHT.minusSeconds(1));
        flushFixtures();

        mvc.perform(get(ROUTE + "/payments", policy.getPolicyNumber())
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId())))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          {"paymentDate":"2026-11-27","amountPaid":34.75,"penaltyAmount":0.00,
                           "transactionReference":"%s-A","paymentMethod":"UPI"},
                          {"paymentDate":"2026-11-27","amountPaid":7.00,"penaltyAmount":7.00,
                           "transactionReference":"%s-B","paymentMethod":"UPI"},
                          {"paymentDate":"2026-11-26","amountPaid":19.00,"penaltyAmount":0.00,
                           "transactionReference":"%s-C","paymentMethod":"UPI"}
                        ]
                        """.formatted(reference, reference, reference), JsonCompareMode.STRICT));
    }

    @Test
    void customerHistoryPaginatesAcrossOwnedPoliciesInGlobalOrder() throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        Customer other = saveCustomer("ACTIVE");
        Policy first = savePolicy(customer, "100.00");
        Policy second = savePolicy(customer, "100.00");
        Policy foreign = savePolicy(other, "100.00");
        PremiumInstallment firstInstallment = saveInstallment(first, 1, DUE_DATE, "49.00");
        PremiumInstallment secondInstallment = saveInstallment(second, 1, DUE_DATE, "26.00");
        PremiumInstallment foreignInstallment = saveInstallment(foreign, 1, DUE_DATE, "35.00");
        String reference = UUID.randomUUID().toString();
        savePayment(firstInstallment, reference + "-B", "35.00", "5.00", KOLKATA_MIDNIGHT);
        savePayment(secondInstallment, reference + "-A", "26.00", "0.00", KOLKATA_MIDNIGHT);
        savePayment(firstInstallment, reference + "-C", "19.00", "0.00", KOLKATA_MIDNIGHT.minusSeconds(1));
        savePayment(foreignInstallment, reference + "-D", "35.00", "0.00", KOLKATA_MIDNIGHT.plusSeconds(1));
        flushFixtures();

        mvc.perform(get(CUSTOMER_HISTORY).param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId())))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"page":0,"size":2,"hasNext":true,"items":[
                          {"policyNumber":"%s","paymentDate":"2026-11-27","amountPaid":26.00,"penaltyAmount":0.00,
                           "transactionReference":"%s-A","paymentMethod":"UPI"},
                          {"policyNumber":"%s","paymentDate":"2026-11-27","amountPaid":35.00,"penaltyAmount":5.00,
                           "transactionReference":"%s-B","paymentMethod":"UPI"}
                        ]}
                        """.formatted(second.getPolicyNumber(), reference, first.getPolicyNumber(), reference), JsonCompareMode.STRICT));
        mvc.perform(get(CUSTOMER_HISTORY).param("size", "2").param("page", "1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].transactionReference").value(reference + "-C"));
        mvc.perform(get(CUSTOMER_HISTORY).param("customerId", customer.getCustomerId().toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(other.getCustomerId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].policyNumber").value(foreign.getPolicyNumber()))
                .andExpect(jsonPath("$.items[0].transactionReference").value(reference + "-D"));
    }

    @Test
    void customerHistoryHandlesEmptyHistoryInvalidPaginationAndAuthentication() throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        Customer inactive = saveCustomer("INACTIVE");
        flushFixtures();
        String token = bearer(customer.getCustomerId());

        mvc.perform(get(CUSTOMER_HISTORY).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items":[],"page":0,"size":20,"hasNext":false}
                        """, JsonCompareMode.STRICT));
        mvc.perform(get(CUSTOMER_HISTORY).param("size", "101").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
        mvc.perform(get(CUSTOMER_HISTORY).param("page", "not-a-number").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
        mvc.perform(get(CUSTOMER_HISTORY)).andExpect(status().isUnauthorized());
        mvc.perform(get(CUSTOMER_HISTORY).header(HttpHeaders.AUTHORIZATION, expiredBearer(customer.getCustomerId())))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(CUSTOMER_HISTORY).header(HttpHeaders.AUTHORIZATION, bearer(inactive.getCustomerId())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void simulatedBusinessDateAffectsReadsAndBlocksPaymentWrites() throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        Policy policy = savePolicy(customer, "100.00");
        PremiumInstallment installment = saveInstallment(policy, 1, DUE_DATE, "0.00");
        flushFixtures();
        String token = bearer(customer.getCustomerId());
        var simulatedTime = new PaymentBusinessTime(Clock.fixed(KOLKATA_MIDNIGHT, ZoneOffset.UTC),
                DUE_DATE.plusMonths(1).plusDays(2));
        when(businessTime.capture()).thenReturn(simulatedTime.capture());
        when(businessTime.isOverrideActive()).thenReturn(true);

        mvc.perform(get(ROUTE + "/installments", policy.getPolicyNumber()).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].paymentStatus").value("OVERDUE"))
                .andExpect(jsonPath("$[0].applicablePenalty").value(10.00));
        mvc.perform(post(ROUTE + "/payments", policy.getPolicyNumber()).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"installmentNumbers":[1],"amount":110.00,"paymentMethod":"UPI"}
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("Payment submissions are disabled while the development business-date override is active."));
        mvc.perform(get(CUSTOMER_HISTORY).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        assertThat(entityManager.find(PremiumInstallment.class, installment.getInstallmentId()).getPaidAmount())
                .isEqualByComparingTo("0.00");
    }

    @Test
    void ownedPolicyWithNoScheduleOrHistoryReturnsTheApprovedFallback() throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        Policy policy = savePolicy(customer, "100.00");
        flushFixtures();
        String authorization = bearer(customer.getCustomerId());

        mvc.perform(get(ROUTE, policy.getPolicyNumber()).header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPremiumPaid").value(0))
                .andExpect(jsonPath("$.totalRemainingPremiumAmount").value(100))
                .andExpect(jsonPath("$.policyPaymentStatus").value("UNPAID"));
        for (String suffix : new String[]{"/installments", "/payments"}) {
            mvc.perform(get(ROUTE + suffix, policy.getPolicyNumber()).header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isOk())
                    .andExpect(content().json("[]", JsonCompareMode.STRICT));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/installments", "/payments"})
    void foreignAndUnknownPoliciesReturnTheSameNotFoundProblem(String suffix) throws Exception {
        Customer requester = saveCustomer("ACTIVE");
        Customer owner = saveCustomer("ACTIVE");
        Policy policy = savePolicy(owner, "100.00");
        flushFixtures();

        for (String number : new String[]{policy.getPolicyNumber(), UUID.randomUUID().toString()}) {
            mvc.perform(get(ROUTE + suffix, number)
                            .header(HttpHeaders.AUTHORIZATION, bearer(requester.getCustomerId()))
                            .header("X-Customer-Id", owner.getCustomerId().toString())
                            .param("customerId", owner.getCustomerId().toString()))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.detail").value("Policy not found."));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/installments", "/payments"})
    void protectedReadsRequireAValidTokenForAnActiveCustomer(String suffix) throws Exception {
        Customer active = saveCustomer("ACTIVE");
        Customer inactive = saveCustomer("INACTIVE");
        flushFixtures();
        String path = ROUTE + suffix;

        mvc.perform(get(path, "policy"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        for (String authorization : new String[]{"Bearer invalid-token", expiredBearer(active.getCustomerId()),
                bearer(inactive.getCustomerId()), bearer(UUID.randomUUID())}) {
            mvc.perform(get(path, "policy").header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "policy\t"})
    void invalidPolicyNumbersReturnBadRequest(String number) throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        flushFixtures();

        mvc.perform(get(ROUTE, number).header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Provide a valid policy number."));
    }

    @Test
    void invalidStoredBalanceReturnsAGenericServerError() throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        Policy policy = savePolicy(customer, "100.00");
        saveInstallment(policy, 1, DUE_DATE, "101.00");
        flushFixtures();

        mvc.perform(get(ROUTE + "/installments", policy.getPolicyNumber())
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId())))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Policy payment information could not be retrieved."));
    }

    @Test
    void authenticatedReadsDoNotOpenPaymentWritesOrUnrelatedRoutes() throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        flushFixtures();
        String authorization = bearer(customer.getCustomerId());

        mvc.perform(post(ROUTE + "/installments", "policy").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isForbidden());
        mvc.perform(get(ROUTE + "/other", "policy").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isForbidden());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void serviceOpensItsOwnReadTransactionAgainstPostgres() {
        assertThatThrownBy(() -> paymentService.getPolicyDetails(UUID.randomUUID().toString(), UUID.randomUUID()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    private void useBusinessInstant(Instant instant) {
        when(businessTime.capture()).thenReturn(new PaymentBusinessTime(Clock.fixed(instant, ZoneOffset.UTC)).capture());
    }

    private String bearer(UUID customerId) {
        return "Bearer " + jwtService.generateAccessToken(customerId, "informational@example.com");
    }

    private String expiredBearer(UUID customerId) {
        Instant expiration = Instant.now().minusSeconds(120);
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(Base64.getDecoder().decode(encodedSigningKey)));
        var claims = JwtClaimsSet.builder().subject(customerId.toString())
                .issuedAt(expiration.minusSeconds(900)).expiresAt(expiration).build();
        return "Bearer " + encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private void flushFixtures() {
        entityManager.flush();
        entityManager.clear();
    }

    private Customer saveCustomer(String status) {
        var customer = new Customer();
        customer.setEmail(UUID.randomUUID() + "@example.com");
        customer.setFullName("Payment Read Customer");
        customer.setPasswordHash("unused-in-read-test");
        customer.setDateOfBirth(LocalDate.of(1990, 1, 1));
        customer.setCustomerStatus(status);
        customer.setCreatedAt(KOLKATA_MIDNIGHT);
        customer.setUpdatedAt(KOLKATA_MIDNIGHT);
        entityManager.persist(customer);
        return customer;
    }

    private Policy savePolicy(Customer customer, String totalPremium) {
        var product = new InsuranceProduct();
        product.setProductCode(UUID.randomUUID().toString());
        product.setPolicyName("Payment Read Product");
        product.setPolicyType("HEALTH");
        product.setTermMonths(3);
        product.setPremiumFrequency("MONTHLY");
        product.setPremiumAmount(INSTALLMENT_AMOUNT);
        product.setSumInsured(new BigDecimal("1000.00"));
        product.setMinEntryAge(18);
        product.setMaxEntryAge(65);
        product.setActive(true);
        entityManager.persist(product);

        var policy = new Policy();
        policy.setPolicyNumber("POL-" + UUID.randomUUID());
        policy.setCustomer(customer);
        policy.setProduct(product);
        policy.setStartDate(DUE_DATE);
        policy.setMaturityDate(DUE_DATE.plusMonths(3).minusDays(1));
        policy.setPremiumFrequency(product.getPremiumFrequency());
        policy.setPremiumAmount(product.getPremiumAmount());
        policy.setSumInsured(product.getSumInsured());
        policy.setTotalPremiumPayable(new BigDecimal(totalPremium));
        policy.setPolicyStatus("ACTIVE");
        policy.setCreatedAt(KOLKATA_MIDNIGHT);
        entityManager.persist(policy);
        return policy;
    }

    private PremiumInstallment saveInstallment(Policy policy, int number, LocalDate dueDate, String amountPaid) {
        var installment = new PremiumInstallment();
        installment.setPolicy(policy);
        installment.setInstallmentNumber(number);
        installment.setDueDate(dueDate);
        installment.setGracePeriodEndDate(dueDate.plusMonths(1));
        installment.setScheduledAmount(INSTALLMENT_AMOUNT);
        installment.setPaidAmount(new BigDecimal(amountPaid));
        installment.setPaymentStatus("PENDING");
        entityManager.persist(installment);
        return installment;
    }

    private void savePayment(PremiumInstallment installment, String reference, String amount, String penalty,
            Instant createdAt) {
        var payment = new Payment();
        payment.setInstallment(installment);
        payment.setTransactionReference(reference);
        payment.setAmountPaid(new BigDecimal(amount));
        payment.setPenaltyAmount(new BigDecimal(penalty));
        payment.setPaymentMethod("UPI");
        payment.setPaymentDate(new PaymentBusinessTime(Clock.fixed(createdAt, ZoneOffset.UTC)).capture().businessDate());
        payment.setCreatedAt(createdAt);
        entityManager.persist(payment);
    }
}
