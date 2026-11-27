package com.healthdekho.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.entity.Policy;
import com.healthdekho.entity.PremiumInstallment;
import com.healthdekho.enums.PaymentMethod;
import com.healthdekho.repository.PaymentRepository;
import com.healthdekho.repository.PremiumInstallmentRepository;
import com.healthdekho.security.JwtService;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentSubmissionTests {

    private static final String ROUTE = "/api/policies/by-number/{policyNumber}/payments";
    private static final Instant MIDNIGHT = Instant.parse("2026-11-26T18:30:00Z");
    private static final LocalDate DUE = LocalDate.of(2026, 10, 26);
    private static final LocalDate FUTURE_DUE = LocalDate.of(2026, 12, 26);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private PremiumInstallmentRepository installmentRepository;
    @Value("${JWT_SECRET}")
    private String encodedSigningKey;

    @MockitoBean
    private PaymentBusinessTime businessTime;
    @MockitoSpyBean
    private PaymentTransactionReferenceGenerator referenceGenerator;

    @BeforeEach
    void setBusinessTime() {
        useInstant(MIDNIGHT);
    }

    @ParameterizedTest
    @EnumSource(PaymentMethod.class)
    void supportsEveryPaymentMethodAndMarksAFutureInstallmentPaidImmediately(PaymentMethod method) throws Exception {
        var policy = savePolicy(saveCustomer("ACTIVE"), "100.00");
        saveInstallment(policy, 1, FUTURE_DUE, "100.00", "0.00");
        flushFixtures();

        submit(policy, "[1]", "100.00", method.name())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.policyNumber").value(policy.getPolicyNumber()))
                .andExpect(jsonPath("$.paymentMethod").value(method.name()))
                .andExpect(jsonPath("$.totalAmountPaid").value(100))
                .andExpect(jsonPath("$.policyPaymentStatus").value("FULLY_PAID"))
                .andExpect(jsonPath("$.allocations[0].paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.allocations[0].outstandingPremium").value(0));
        var rows = paymentHistory(policy);
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().getPaymentMethod()).isEqualTo(method.name());
        assertThat(rows.getFirst().getPenaltyAmount()).isEqualByComparingTo("0.00");
        var stored = schedule(policy).getFirst();
        assertThat(stored.getDueDate()).isEqualTo(FUTURE_DUE);
        assertThat(stored.getGracePeriodEndDate()).isEqualTo(FUTURE_DUE.plusMonths(1));
        assertThat(stored.getPaymentStatus()).isEqualTo("PAID");
    }

    @Test
    void graceBoundaryRoundsTheFirstLatePenaltyAndRepeatPaymentsCollectOnlyPrincipal() throws Exception {
        var policy = savePolicy(saveCustomer("ACTIVE"), "11.05");
        saveInstallment(policy, 1, DUE, "11.05", "0.00");
        flushFixtures();
        useInstant(MIDNIGHT.minusNanos(1));
        submit(policy, "[1]", "1.00", "UPI").andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentDate").value("2026-11-26"))
                .andExpect(jsonPath("$.allocations[0].penaltyAmount").value(0));
        useInstant(MIDNIGHT);
        submit(policy, "[1]", "1.01", "UPI").andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentDate").value("2026-11-27"))
                .andExpect(jsonPath("$.policyPaymentStatus").value("OVERDUE"))
                .andExpect(jsonPath("$.allocations[0].premiumApplied").value(0))
                .andExpect(jsonPath("$.allocations[0].penaltyAmount").value(1.01))
                .andExpect(jsonPath("$.allocations[0].cumulativePremiumPaid").value(1));
        var penaltyOnly = paymentHistory(policy).getFirst();
        assertThat(penaltyOnly.getAmountPaid()).isEqualByComparingTo("1.01");
        assertThat(penaltyOnly.getPenaltyAmount()).isEqualByComparingTo("1.01");
        assertThat(schedule(policy).getFirst().getPaidAmount()).isEqualByComparingTo("1.00");

        submit(policy, "[1]", "2.00", "UPI").andExpect(status().isCreated())
                .andExpect(jsonPath("$.allocations[0].penaltyAmount").value(0))
                .andExpect(jsonPath("$.allocations[0].paymentStatus").value("OVERDUE"));
        submit(policy, "[1]", "8.05", "UPI").andExpect(status().isCreated())
                .andExpect(jsonPath("$.policyPaymentStatus").value("FULLY_PAID"));
        assertThat(paymentHistory(policy)).hasSize(4);
        assertThat(schedule(policy).getFirst().getPaidAmount()).isEqualByComparingTo("11.05");
    }

    @Test
    void latePaymentWithZeroRoundedPenaltyStillCreatesLateEvidence() throws Exception {
        var policy = savePolicy(saveCustomer("ACTIVE"), "0.04");
        var installment = saveInstallment(policy, 1, DUE, "0.04", "0.00");
        flushFixtures();
        submit(policy, "[1]", "0.01", "UPI").andExpect(status().isCreated())
                .andExpect(jsonPath("$.allocations[0].penaltyAmount").value(0));
        assertThat(paymentRepository.findInstallmentIdsWithLatePayments(policy.getPolicyId(),
                policy.getCustomer().getCustomerId(), List.of(installment.getInstallmentId())))
                .containsExactly(installment.getInstallmentId());
        submit(policy, "[1]", "0.03", "UPI").andExpect(status().isCreated())
                .andExpect(jsonPath("$.policyPaymentStatus").value("FULLY_PAID"));
    }

    @Test
    void allocatesByDueDateThenNumberAndUsesOneTimestampAndUniqueReferences() throws Exception {
        var policy = savePolicy(saveCustomer("ACTIVE"), "400.00");
        saveInstallment(policy, 1, FUTURE_DUE, "100.00", "0.00");
        saveInstallment(policy, 2, FUTURE_DUE, "100.00", "0.00");
        saveInstallment(policy, 3, DUE, "100.00", "0.00");
        saveInstallment(policy, 4, DUE, "100.00", "0.00");
        flushFixtures();
        useInstant(MIDNIGHT.plusNanos(123456789));

        submit(policy, "[2, 3, 1]", "230.00", "UPI").andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdAt").value("2026-11-26T18:30:00.123456Z"))
                .andExpect(jsonPath("$.paymentDate").value("2026-11-27"))
                .andExpect(jsonPath("$.policyPaymentStatus").value("OVERDUE"))
                .andExpect(jsonPath("$.allocations[0].installmentNumber").value(3))
                .andExpect(jsonPath("$.allocations[0].amountPaid").value(110))
                .andExpect(jsonPath("$.allocations[0].premiumApplied").value(100))
                .andExpect(jsonPath("$.allocations[0].penaltyAmount").value(10))
                .andExpect(jsonPath("$.allocations[1].installmentNumber").value(1))
                .andExpect(jsonPath("$.allocations[2].installmentNumber").value(2))
                .andExpect(jsonPath("$.allocations[2].cumulativePremiumPaid").value(20));
        verify(businessTime).capture();

        var rows = paymentHistory(policy);
        assertThat(rows).hasSize(3);
        assertThat(rows).extracting(payment -> payment.getTransactionReference()).doesNotHaveDuplicates()
                .allMatch(reference -> reference.startsWith("HDP-PAY-"));
        assertThat(rows).allMatch(payment -> payment.getCreatedAt().equals(MIDNIGHT.plusNanos(123456000))
                && payment.getPaymentDate().equals(LocalDate.of(2026, 11, 27)));
        assertThat(rows).anyMatch(payment -> payment.getAmountPaid().compareTo(money("110.00")) == 0
                && payment.getPenaltyAmount().compareTo(money("10.00")) == 0);
        assertThat(schedule(policy)).extracting(PremiumInstallment::getPaidAmount)
                .containsExactly(money("100.00"), money("20.00"), money("100.00"), money("0.00"));
    }

    @Test
    void exactZeroRemainderLeavesEvenAnOverdueLaterSelectionUntouched() throws Exception {
        var policy = savePolicy(saveCustomer("ACTIVE"), "200.00");
        saveInstallment(policy, 1, DUE.minusDays(1), "100.00", "0.00");
        saveInstallment(policy, 2, DUE, "100.00", "0.00");
        flushFixtures();
        submit(policy, "[2, 1]", "110.00", "UPI").andExpect(status().isCreated())
                .andExpect(jsonPath("$.allocations.length()").value(1))
                .andExpect(jsonPath("$.policyPaymentStatus").value("OVERDUE"));
        var untouched = schedule(policy).getLast();
        assertThat(untouched.getPaidAmount()).isEqualByComparingTo("0.00");
        assertThat(untouched.getPaymentStatus()).isEqualTo("PENDING");
        assertThat(paymentHistory(policy)).hasSize(1);
    }

    @Test
    void partiallyPaidPolicyTakesPrecedenceOverUnpaidButPaidAndPendingAloneIsUnpaid() throws Exception {
        var policy = savePolicy(saveCustomer("ACTIVE"), "200.00");
        saveInstallment(policy, 1, FUTURE_DUE, "100.00", "0.00");
        saveInstallment(policy, 2, FUTURE_DUE.plusMonths(1), "100.00", "0.00");
        flushFixtures();
        submit(policy, "[1]", "100.00", "UPI").andExpect(status().isCreated())
                .andExpect(jsonPath("$.policyPaymentStatus").value("UNPAID"));
        submit(policy, "[2]", "20.00", "UPI").andExpect(status().isCreated())
                .andExpect(jsonPath("$.policyPaymentStatus").value("PARTIALLY_PAID"));
    }

    @Test
    void rejectsInvalidLaterSelectionsAndExcessOrInsufficientPaymentsBeforeWriting() throws Exception {
        var policy = savePolicy(saveCustomer("ACTIVE"), "300.00");
        saveInstallment(policy, 1, DUE.minusDays(1), "100.00", "0.00");
        saveInstallment(policy, 2, DUE, "100.00", "0.00");
        saveInstallment(policy, 3, FUTURE_DUE, "100.00", "100.00");
        flushFixtures();
        submit(policy, "[1, 3]", "110.00", "UPI").andExpect(status().isConflict());
        submit(policy, "[1, 4]", "110.00", "UPI").andExpect(status().isBadRequest());
        submit(policy, "[1, 1]", "110.00", "UPI").andExpect(status().isBadRequest());
        submit(policy, "[1, 2]", "220.01", "UPI").andExpect(status().isUnprocessableEntity());
        submit(policy, "[1, 2]", "119.99", "UPI").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("Remaining amount cannot cover the next installment penalty"));
        submit(policy, "[1]", "9.99", "UPI").andExpect(status().isUnprocessableEntity());
        assertThat(paymentHistory(policy)).isEmpty();
        assertThat(schedule(policy)).extracting(PremiumInstallment::getPaidAmount)
                .containsExactly(money("0.00"), money("0.00"), money("100.00"));
    }

    @Test
    void rejectsAPlannedCollectedAmountBeyondTheDatabaseColumnRange() throws Exception {
        var policy = savePolicy(saveCustomer("ACTIVE"), "99999999999999999.99");
        saveInstallment(policy, 1, DUE, "99999999999999999.99", "0.00");
        flushFixtures();
        submit(policy, "[1]", "100000000000000000.00", "UPI").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("The amount for an installment exceeds the supported payment range."));
        assertThat(paymentHistory(policy)).isEmpty();
        assertThat(schedule(policy).getFirst().getPaidAmount()).isEqualByComparingTo("0.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "[null]", "[1.0]", "[\"1\"]", "[true]", "[2147483648]"})
    void rejectsInvalidInstallmentNumbers(String selection) throws Exception {
        var policy = savePolicy(saveCustomer("ACTIVE"), "100.00");
        saveInstallment(policy, 1, FUTURE_DUE, "100.00", "0.00");
        flushFixtures();
        submit(policy, selection, "10.00", "UPI").andExpect(status().isBadRequest());
        assertThat(paymentHistory(policy)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "10.000", "\"10.00\"", "true", "null"})
    void rejectsInvalidAmounts(String amount) throws Exception {
        var policy = savePolicy(saveCustomer("ACTIVE"), "100.00");
        saveInstallment(policy, 1, FUTURE_DUE, "100.00", "0.00");
        flushFixtures();
        submit(policy, "[1]", amount, "UPI").andExpect(status().isBadRequest());
        assertThat(paymentHistory(policy)).isEmpty();
    }

    @Test
    void rejectsMalformedJsonAndUnsupportedOrNonStringMethods() throws Exception {
        var policy = savePolicy(saveCustomer("ACTIVE"), "100.00");
        saveInstallment(policy, 1, FUTURE_DUE, "100.00", "0.00");
        flushFixtures();
        for (String request : List.of("{", request("[1]", "10", "\"CASH\""),
                request("[1]", "10", "0"), request("[1]", "10", "null"), "{}")) {
            submit(policy.getPolicyNumber(), bearer(ownerId(policy)), request).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Provide a valid payment request."));
        }
        assertThat(paymentHistory(policy)).isEmpty();
    }

    @Test
    void scopesInstallmentNumbersToTheOwnedPolicyAndIgnoresSpoofedIdentity() throws Exception {
        var owner = saveCustomer("ACTIVE");
        var foreign = savePolicy(saveCustomer("ACTIVE"), "200.00");
        var owned = savePolicy(owner, "100.00");
        saveInstallment(owned, 1, FUTURE_DUE, "100.00", "0.00");
        saveInstallment(foreign, 1, FUTURE_DUE, "100.00", "0.00");
        saveInstallment(foreign, 2, FUTURE_DUE, "100.00", "0.00");
        flushFixtures();
        String body = request("[1]", "10.00", "\"UPI\"");
        for (String number : List.of(foreign.getPolicyNumber(), UUID.randomUUID().toString())) {
            mvc.perform(post(ROUTE, number).header(HttpHeaders.AUTHORIZATION, bearer(owner.getCustomerId()))
                            .param("customerId", ownerId(foreign).toString())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.detail").value("Policy not found."));
        }
        submit(owned, "[1, 2]", "10.00", "UPI").andExpect(status().isBadRequest());
        submit(owned, "[1]", "10.00", "UPI").andExpect(status().isCreated());
        assertThat(paymentHistory(owned)).hasSize(1);
        assertThat(paymentHistory(foreign)).isEmpty();
    }

    @Test
    void requiresValidJwtForAnActiveCustomer() throws Exception {
        var active = saveCustomer("ACTIVE");
        var inactive = saveCustomer("INACTIVE");
        flushFixtures();
        String body = request("[1]", "10.00", "\"UPI\"");
        mvc.perform(post(ROUTE, "policy").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized()).andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        for (String authorization : List.of("Bearer invalid-token", expiredBearer(active.getCustomerId()),
                bearer(inactive.getCustomerId()), bearer(UUID.randomUUID()))) {
            submit("policy", authorization, body).andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rollsBackAllWritesWhenTheSecondAllocationViolatesTheDatabaseUniqueConstraint() throws Exception {
        var policy = transactions.execute(transaction -> {
            var fixture = savePolicy(saveCustomer("ACTIVE"), "200.00");
            saveInstallment(fixture, 1, FUTURE_DUE, "100.00", "0.00");
            saveInstallment(fixture, 2, FUTURE_DUE, "100.00", "0.00");
            return fixture;
        });
        String reference = "ROLLBACK-" + UUID.randomUUID();
        doReturn(reference, reference).doCallRealMethod().when(referenceGenerator).nextReference();
        try {
            submit(policy, "[1, 2]", "200.00", "UPI").andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail").value("A payment reference could not be assigned. Please retry."));
            verify(referenceGenerator, org.mockito.Mockito.times(2)).nextReference();
            assertThat(paymentHistory(policy)).isEmpty();
            var unchanged = schedule(policy);
            assertThat(unchanged).extracting(PremiumInstallment::getPaidAmount)
                    .containsExactly(money("0.00"), money("0.00"));
            assertThat(unchanged).extracting(PremiumInstallment::getPaymentStatus)
                    .containsExactly("PENDING", "PENDING");

            submit(policy, "[1, 2]", "200.00", "UPI").andExpect(status().isCreated());
            assertThat(paymentHistory(policy)).hasSize(2);
            assertThat(schedule(policy)).extracting(PremiumInstallment::getPaymentStatus)
                    .containsExactly("PAID", "PAID");
        } finally {
            transactions.executeWithoutResult(transaction -> {
                jdbc.update("delete from premium_payment where installment_id in "
                        + "(select installment_id from premium_installment where policy_id = ?)", policy.getPolicyId());
                jdbc.update("delete from premium_installment where policy_id = ?", policy.getPolicyId());
                jdbc.update("delete from customer_policy where policy_id = ?", policy.getPolicyId());
                jdbc.update("delete from insurance_product where product_id = ?", policy.getProduct().getProductId());
                jdbc.update("delete from customer where customer_id = ?", ownerId(policy));
            });
        }
    }

    private ResultActions submit(Policy policy, String selection, String amount, String method) throws Exception {
        return submit(policy.getPolicyNumber(), bearer(ownerId(policy)), request(selection, amount, "\"" + method + "\""));
    }

    private ResultActions submit(String policyNumber, String authorization, String body) throws Exception {
        return mvc.perform(post(ROUTE, policyNumber).header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String request(String selection, String amount, String method) {
        return """
                {"installmentNumbers": %s, "amount": %s, "paymentMethod": %s}
                """.formatted(selection, amount, method);
    }

    private List<com.healthdekho.entity.Payment> paymentHistory(Policy policy) {
        return paymentRepository.findPolicyHistory(policy.getPolicyId(), ownerId(policy));
    }

    private List<PremiumInstallment> schedule(Policy policy) {
        return installmentRepository.findSchedule(policy.getPolicyId(), ownerId(policy));
    }

    private static UUID ownerId(Policy policy) {
        return policy.getCustomer().getCustomerId();
    }

    private void useInstant(Instant instant) {
        when(businessTime.capture()).thenReturn(new PaymentBusinessTime(Clock.fixed(instant, ZoneOffset.UTC)).capture());
    }

    private String bearer(UUID customerId) {
        return "Bearer " + jwtService.generateAccessToken(customerId, "payment-test@example.com");
    }

    private String expiredBearer(UUID customerId) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(Base64.getDecoder().decode(encodedSigningKey)));
        Instant expiration = Instant.now().minusSeconds(120);
        var claims = JwtClaimsSet.builder().subject(customerId.toString())
                .issuedAt(expiration.minusSeconds(900)).expiresAt(expiration).build();
        return "Bearer " + encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                claims)).getTokenValue();
    }

    private void flushFixtures() {
        entityManager.flush();
        entityManager.clear();
    }

    private Customer saveCustomer(String status) {
        var customer = new Customer();
        customer.setEmail(UUID.randomUUID() + "@example.com");
        customer.setFullName("Payment Submission Customer");
        customer.setPasswordHash("unused-in-payment-test");
        customer.setDateOfBirth(LocalDate.of(1990, 1, 1));
        customer.setCustomerStatus(status);
        customer.setCreatedAt(MIDNIGHT);
        customer.setUpdatedAt(MIDNIGHT);
        entityManager.persist(customer);
        return customer;
    }

    private Policy savePolicy(Customer customer, String totalPremium) {
        var product = new InsuranceProduct();
        product.setProductCode(UUID.randomUUID().toString());
        product.setPolicyName("Payment Submission Product");
        product.setPolicyType("HEALTH");
        product.setTermMonths(4);
        product.setPremiumFrequency("MONTHLY");
        product.setPremiumAmount(money("100.00"));
        product.setSumInsured(money("1000.00"));
        product.setMinEntryAge(18);
        product.setMaxEntryAge(65);
        product.setActive(true);
        entityManager.persist(product);

        var policy = new Policy();
        policy.setPolicyNumber("PAYMENT-" + UUID.randomUUID());
        policy.setCustomer(customer);
        policy.setProduct(product);
        policy.setStartDate(DUE);
        policy.setMaturityDate(DUE.plusMonths(4).minusDays(1));
        policy.setPremiumFrequency(product.getPremiumFrequency());
        policy.setPremiumAmount(product.getPremiumAmount());
        policy.setSumInsured(product.getSumInsured());
        policy.setTotalPremiumPayable(money(totalPremium));
        policy.setPolicyStatus("ACTIVE");
        policy.setCreatedAt(MIDNIGHT);
        entityManager.persist(policy);
        return policy;
    }

    private PremiumInstallment saveInstallment(Policy policy, int number, LocalDate dueDate, String scheduled,
            String paid) {
        var installment = new PremiumInstallment();
        installment.setPolicy(policy);
        installment.setInstallmentNumber(number);
        installment.setDueDate(dueDate);
        installment.setGracePeriodEndDate(dueDate.plusMonths(1));
        installment.setScheduledAmount(money(scheduled));
        installment.setPaidAmount(money(paid));
        installment.setPaymentStatus("PENDING");
        entityManager.persist(installment);
        return installment;
    }

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }
}
