package com.healthdekho;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.entity.Payment;
import com.healthdekho.entity.Policy;
import com.healthdekho.entity.PremiumInstallment;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.repository.InsuranceProductRepository;
import com.healthdekho.repository.PaymentRepository;
import com.healthdekho.repository.PolicyRepository;
import com.healthdekho.repository.PremiumInstallmentRepository;

import jakarta.persistence.EntityManager;

@SpringBootTest
@Transactional
class PaymentJpaMappingTests {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Instant PROCESSING_INSTANT = Instant.parse("2026-11-26T18:45:00Z");
    private static final LocalDate BUSINESS_DATE = LocalDate.of(2026, 11, 27);
    private static final LocalDate DUE_DATE = LocalDate.of(2026, 10, 26);
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private InsuranceProductRepository productRepository;

    @Autowired
    private PolicyRepository policyRepository;

    @Autowired
    private PremiumInstallmentRepository installmentRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void paymentRoundTripsThroughPostgresWithTheExistingColumnsAndLazyForeignKey() {
        PremiumInstallment installment = saveInstallment(savePolicy(saveCustomer()), 1, DUE_DATE);
        Payment payment = newPayment(installment, PROCESSING_INSTANT, new BigDecimal("1100.00"),
                new BigDecimal("100.00"));
        UUID paymentId = paymentRepository.saveAndFlush(payment).getPaymentId();
        UUID installmentId = installment.getInstallmentId();
        assertThat(paymentId).isNotNull();
        assertThat(payment.getPaymentDate()).isEqualTo(BUSINESS_DATE);

        assertThat(jdbc.queryForMap("SELECT * FROM premium_payment WHERE payment_id = ?", paymentId))
                .containsEntry("payment_id", paymentId)
                .containsEntry("installment_id", installmentId)
                .containsEntry("transaction_reference", payment.getTransactionReference())
                .containsEntry("amount_paid", new BigDecimal("1100.00"))
                .containsEntry("penalty_amount", new BigDecimal("100.00"))
                .containsEntry("payment_method", "UPI")
                .containsEntry("payment_date", Date.valueOf(BUSINESS_DATE))
                .containsEntry("created_at", Timestamp.from(PROCESSING_INSTANT));

        entityManager.clear();
        Payment loaded = paymentRepository.findById(paymentId).orElseThrow();
        var persistence = entityManager.getEntityManagerFactory().getPersistenceUnitUtil();
        assertThat(persistence.isLoaded(loaded, "installment")).isFalse();
        assertThat(loaded).usingRecursiveComparison().ignoringFields("installment").isEqualTo(payment);
        assertThat(loaded.getInstallment().getInstallmentId()).isEqualTo(installmentId);
        assertThat(loaded.getInstallment().getInstallmentNumber()).isEqualTo(1);
    }

    @Test
    void postgresqlRejectsADuplicateTransactionReferenceAcrossInstallments() {
        Policy policy = savePolicy(saveCustomer());
        var first = savePayment(saveInstallment(policy, 1, DUE_DATE), BUSINESS_DATE, ZERO);
        var duplicate = newPayment(saveInstallment(policy, 2, DUE_DATE.plusMonths(1)), PROCESSING_INSTANT,
                new BigDecimal("100.00"), ZERO);
        duplicate.setTransactionReference(first.getTransactionReference());

        assertThatThrownBy(() -> paymentRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .isInstanceOfSatisfying(SQLException.class, exception -> assertThat(exception.getSQLState())
                        .isEqualTo("23505"));
    }

    @Test
    void returnsMultiplePaymentsInPolicyAndInstallmentHistoryWithOwnerIsolation() {
        Customer owner = saveCustomer();
        Customer otherOwner = saveCustomer();
        Policy policy = savePolicy(owner);
        var firstInstallment = saveInstallment(policy, 1, DUE_DATE);
        var secondInstallment = saveInstallment(policy, 2, DUE_DATE.plusMonths(1));
        var older = savePayment(firstInstallment, BUSINESS_DATE.minusDays(3), ZERO);
        var newer = savePayment(firstInstallment, BUSINESS_DATE.minusDays(1), ZERO);
        var latest = savePayment(secondInstallment, BUSINESS_DATE, ZERO);
        var foreignInstallment = saveInstallment(savePolicy(otherOwner), 1, DUE_DATE);
        savePayment(foreignInstallment, BUSINESS_DATE, ZERO);
        entityManager.clear();

        UUID policyId = policy.getPolicyId();
        UUID ownerId = owner.getCustomerId();
        assertThat(policyRepository.findByPolicyNumberAndCustomer_CustomerId(policy.getPolicyNumber(), ownerId))
                .map(Policy::getPolicyId).contains(policyId);
        assertThat(policyRepository.findByPolicyNumberAndCustomer_CustomerId(
                policy.getPolicyNumber(), otherOwner.getCustomerId())).isEmpty();
        assertThat(paymentRepository.findPolicyHistory(policyId, ownerId)).extracting(Payment::getPaymentId)
                .containsExactly(latest.getPaymentId(), newer.getPaymentId(), older.getPaymentId());
        assertThat(paymentRepository.findInstallmentHistory(policyId, ownerId, firstInstallment.getInstallmentId()))
                .extracting(Payment::getPaymentId).containsExactly(newer.getPaymentId(), older.getPaymentId());
        assertThat(paymentRepository.findPolicyHistory(policyId, otherOwner.getCustomerId())).isEmpty();
        assertThat(paymentRepository.findInstallmentHistory(policyId, otherOwner.getCustomerId(),
                firstInstallment.getInstallmentId())).isEmpty();
        assertThat(paymentRepository.findInstallmentHistory(policyId, ownerId, foreignInstallment.getInstallmentId()))
                .isEmpty();
    }

    @Test
    void ordersCompleteAndSelectedSchedulesAndExcludesInstallmentsOutsideTheOwnedPolicy() {
        Customer owner = saveCustomer();
        Customer otherOwner = saveCustomer();
        Policy policy = savePolicy(owner);
        var third = saveInstallment(policy, 3, DUE_DATE);
        var first = saveInstallment(policy, 1, DUE_DATE.plusMonths(1));
        var second = saveInstallment(policy, 2, DUE_DATE);
        var sameOwnerDifferentPolicy = saveInstallment(savePolicy(owner), 1, DUE_DATE);
        var differentOwner = saveInstallment(savePolicy(otherOwner), 1, DUE_DATE);
        entityManager.clear();

        UUID policyId = policy.getPolicyId();
        UUID ownerId = owner.getCustomerId();
        var selectedIds = List.of(third.getInstallmentId(), first.getInstallmentId(),
                sameOwnerDifferentPolicy.getInstallmentId(), second.getInstallmentId(), differentOwner.getInstallmentId());
        assertThat(installmentRepository.findSchedule(policyId, ownerId))
                .extracting(PremiumInstallment::getInstallmentNumber).containsExactly(1, 2, 3);
        assertThat(installmentRepository.findSelectedForPolicy(policyId, ownerId, selectedIds))
                .extracting(PremiumInstallment::getInstallmentId)
                .containsExactly(second.getInstallmentId(), third.getInstallmentId(), first.getInstallmentId());
        assertThat(installmentRepository.findSchedule(policyId, otherOwner.getCustomerId())).isEmpty();
        assertThat(installmentRepository.findSelectedForPolicy(policyId, otherOwner.getCustomerId(), selectedIds))
                .isEmpty();
    }

    @Test
    void detectsDistinctLatePaymentEvidenceIncludingZeroPenaltyWithinTheOwnedSelection() {
        Customer owner = saveCustomer();
        Customer otherOwner = saveCustomer();
        Policy policy = savePolicy(owner);
        var onGraceEnd = saveInstallment(policy, 1, DUE_DATE);
        var late = saveInstallment(policy, 2, DUE_DATE);
        var lateWithZeroPenalty = saveInstallment(policy, 3, DUE_DATE);
        var unselectedLate = saveInstallment(policy, 4, DUE_DATE);
        var otherPolicyLate = saveInstallment(savePolicy(owner), 1, DUE_DATE);
        var otherOwnerLate = saveInstallment(savePolicy(otherOwner), 1, DUE_DATE);
        LocalDate graceEnd = DUE_DATE.plusMonths(1);
        savePayment(onGraceEnd, graceEnd, ZERO);
        savePayment(late, graceEnd.plusDays(1), new BigDecimal("10.00"));
        savePayment(late, graceEnd.plusDays(2), ZERO);
        savePayment(lateWithZeroPenalty, graceEnd.plusDays(1), ZERO);
        savePayment(unselectedLate, graceEnd.plusDays(1), ZERO);
        savePayment(otherPolicyLate, graceEnd.plusDays(1), ZERO);
        savePayment(otherOwnerLate, graceEnd.plusDays(1), ZERO);
        entityManager.clear();

        var selectedIds = List.of(onGraceEnd.getInstallmentId(), late.getInstallmentId(),
                lateWithZeroPenalty.getInstallmentId(), otherPolicyLate.getInstallmentId(),
                otherOwnerLate.getInstallmentId());
        assertThat(paymentRepository.findInstallmentIdsWithLatePayments(policy.getPolicyId(), owner.getCustomerId(),
                selectedIds)).containsExactlyInAnyOrder(late.getInstallmentId(), lateWithZeroPenalty.getInstallmentId());
        assertThat(paymentRepository.findInstallmentIdsWithLatePayments(policy.getPolicyId(),
                otherOwner.getCustomerId(), selectedIds)).isEmpty();
    }

    private Customer saveCustomer() {
        var customer = new Customer();
        customer.setEmail(UUID.randomUUID() + "@example.com");
        customer.setFullName("Payment Mapping Test Customer");
        customer.setPasswordHash("unused-in-payment-mapping-test");
        customer.setDateOfBirth(LocalDate.of(1995, 5, 15));
        customer.setCustomerStatus("ACTIVE");
        customer.setCreatedAt(PROCESSING_INSTANT);
        customer.setUpdatedAt(PROCESSING_INSTANT);
        return customerRepository.saveAndFlush(customer);
    }

    private Policy savePolicy(Customer customer) {
        var product = new InsuranceProduct();
        product.setProductCode(UUID.randomUUID().toString());
        product.setPolicyName("Payment Mapping Test Product");
        product.setPolicyType("HEALTH");
        product.setTermMonths(12);
        product.setPremiumFrequency("MONTHLY");
        product.setPremiumAmount(new BigDecimal("2000.00"));
        product.setSumInsured(new BigDecimal("500000.00"));
        product.setMinEntryAge(18);
        product.setMaxEntryAge(65);
        product.setActive(true);
        productRepository.saveAndFlush(product);

        var policy = new Policy();
        policy.setPolicyNumber(UUID.randomUUID().toString());
        policy.setCustomer(customer);
        policy.setProduct(product);
        policy.setStartDate(DUE_DATE);
        policy.setMaturityDate(DUE_DATE.plusMonths(product.getTermMonths()).minusDays(1));
        policy.setPremiumFrequency(product.getPremiumFrequency());
        policy.setPremiumAmount(product.getPremiumAmount());
        policy.setSumInsured(product.getSumInsured());
        policy.setTotalPremiumPayable(new BigDecimal("24000.00"));
        policy.setPolicyStatus("ACTIVE");
        policy.setCreatedAt(PROCESSING_INSTANT);
        return policyRepository.saveAndFlush(policy);
    }

    private PremiumInstallment saveInstallment(Policy policy, int number, LocalDate dueDate) {
        var installment = new PremiumInstallment();
        installment.setPolicy(policy);
        installment.setInstallmentNumber(number);
        installment.setDueDate(dueDate);
        installment.setGracePeriodEndDate(dueDate.plusMonths(1));
        installment.setScheduledAmount(policy.getPremiumAmount());
        installment.setPaidAmount(ZERO);
        installment.setPaymentStatus("PENDING");
        return installmentRepository.saveAndFlush(installment);
    }

    private Payment savePayment(PremiumInstallment installment, LocalDate businessDate, BigDecimal penaltyAmount) {
        Instant processedAt = businessDate.atTime(12, 0).atZone(BUSINESS_ZONE).toInstant();
        return paymentRepository.saveAndFlush(newPayment(installment, processedAt, new BigDecimal("100.00"),
                penaltyAmount));
    }

    private Payment newPayment(PremiumInstallment installment, Instant processedAt, BigDecimal amount,
            BigDecimal penaltyAmount) {
        var payment = new Payment();
        payment.setInstallment(installment);
        payment.setTransactionReference(UUID.randomUUID().toString());
        payment.setAmountPaid(amount);
        payment.setPenaltyAmount(penaltyAmount);
        payment.setPaymentMethod("UPI");
        payment.setPaymentDate(processedAt.atZone(BUSINESS_ZONE).toLocalDate());
        payment.setCreatedAt(processedAt);
        return payment;
    }
}
