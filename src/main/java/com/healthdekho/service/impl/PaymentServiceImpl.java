package com.healthdekho.service.impl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.healthdekho.dto.request.PaymentRequest;
import com.healthdekho.dto.response.CustomerPaymentHistoryResponse;
import com.healthdekho.dto.response.PaymentAllocationResponse;
import com.healthdekho.dto.response.PaymentResponse;
import com.healthdekho.dto.response.PaymentSubmissionResponse;
import com.healthdekho.dto.response.PolicyPaymentDetailsResponse;
import com.healthdekho.dto.response.PremiumInstallmentResponse;
import com.healthdekho.entity.Payment;
import com.healthdekho.entity.Policy;
import com.healthdekho.entity.PremiumInstallment;
import com.healthdekho.repository.PaymentRepository;
import com.healthdekho.repository.PolicyRepository;
import com.healthdekho.repository.PremiumInstallmentRepository;
import com.healthdekho.service.PaymentService;
import com.healthdekho.service.impl.PaymentCalculator.InstallmentSnapshot;
import com.healthdekho.service.impl.PaymentCalculator.PaymentAllocation;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class PaymentServiceImpl implements PaymentService {

    private static final BigDecimal MAX_COLLECTED_PER_INSTALLMENT = new BigDecimal("99999999999999999.99");

    private final PolicyRepository policyRepository;
    private final PremiumInstallmentRepository installmentRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentCalculator calculator;
    private final PaymentBusinessTime businessTime;
    private final PaymentTransactionReferenceGenerator referenceGenerator;

    @Override
    public PolicyPaymentDetailsResponse getPolicyDetails(String policyNumber, UUID customerId) {
        Policy policy = findOwnedPolicy(policyNumber, customerId);
        var schedule = readSchedule(policy.getPolicyId(), customerId, businessTime.capture().businessDate());
        BigDecimal premiumPaid = schedule.stream()
                .map(InstallmentRead::premiumPaid)
                .reduce(new BigDecimal("0.00"), BigDecimal::add);
        var paymentStatus = calculator.derivePolicyPaymentStatus(schedule.stream()
                .map(row -> row.response().paymentStatus())
                .toList());
        BigDecimal totalPremium = policy.getTotalPremiumPayable();

        return new PolicyPaymentDetailsResponse(policy.getPolicyNumber(), policy.getCustomer().getFullName(),
                policy.getProduct().getPolicyName(), policy.getProduct().getTermMonths(), policy.getStartDate(),
                policy.getMaturityDate(), totalPremium, premiumPaid, totalPremium.subtract(premiumPaid), paymentStatus);
    }

    @Override
    public List<PremiumInstallmentResponse> getInstallmentSchedule(String policyNumber, UUID customerId) {
        Policy policy = findOwnedPolicy(policyNumber, customerId);
        return readSchedule(policy.getPolicyId(), customerId, businessTime.capture().businessDate()).stream()
                .map(InstallmentRead::response)
                .toList();
    }

    @Override
    public List<PaymentResponse> getPaymentHistory(String policyNumber, UUID customerId) {
        Policy policy = findOwnedPolicy(policyNumber, customerId);
        return paymentRepository.findPolicyHistory(policy.getPolicyId(), customerId).stream()
                .map(payment -> new PaymentResponse(payment.getPaymentDate(), payment.getAmountPaid(),
                        payment.getPenaltyAmount(), payment.getTransactionReference(), payment.getPaymentMethod()))
                .toList();
    }

    @Override
    public CustomerPaymentHistoryResponse.Page getCustomerPaymentHistory(UUID customerId, Pageable pageable) {
        var history = paymentRepository.findCustomerHistory(customerId, pageable);
        return new CustomerPaymentHistoryResponse.Page(history.getContent(), history.getNumber(),
                history.getSize(), history.hasNext());
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentSubmissionResponse submitPayment(String policyNumber, UUID customerId, PaymentRequest request) {
        if (businessTime.isOverrideActive()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment submissions are disabled while the development business-date override is active.");
        }
        Policy policy = findOwnedPolicy(policyNumber, customerId);
        var installments = installmentRepository.findSchedule(policy.getPolicyId(), customerId);
        var selectedNumbers = new HashSet<>(request.installmentNumbers());
        if (selectedNumbers.size() != request.installmentNumbers().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An installment can only be selected once.");
        }
        var selectedInstallments = installments.stream()
                .filter(installment -> selectedNumbers.contains(installment.getInstallmentNumber()))
                .toList();
        if (selectedInstallments.size() != selectedNumbers.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Every selected installment must belong to the policy.");
        }

        var time = businessTime.capture();
        var processingInstant = time.processingInstant().truncatedTo(ChronoUnit.MICROS);
        var businessDate = time.businessDate();
        var priorLatePayments = findPriorLatePayments(policy.getPolicyId(), customerId, installments);
        var snapshots = selectedInstallments.stream()
                .map(installment -> snapshot(installment, priorLatePayments))
                .toList();
        var plan = allocate(snapshots, request.amount(), businessDate);
        if (plan.allocations().stream()
                .anyMatch(allocation -> allocation.totalCollected().compareTo(MAX_COLLECTED_PER_INSTALLMENT) > 0)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "The amount for an installment exceeds the supported payment range.");
        }

        var allocationsById = plan.allocations().stream()
                .collect(Collectors.toMap(PaymentAllocation::installmentId, Function.identity()));
        var status = calculator.derivePolicyPaymentStatus(installments.stream().map(installment -> {
            var allocation = allocationsById.get(installment.getInstallmentId());
            return allocation == null
                    ? calculator.balance(snapshot(installment, priorLatePayments), businessDate).effectiveStatus()
                    : allocation.statusAfter();
        }).toList());

        var selectedById = selectedInstallments.stream()
                .collect(Collectors.toMap(PremiumInstallment::getInstallmentId, Function.identity()));
        var payments = new ArrayList<Payment>();
        var receipts = new ArrayList<PaymentAllocationResponse>();
        BigDecimal totalCollected = new BigDecimal("0.00");
        for (var allocation : plan.allocations()) {
            var installment = selectedById.get(allocation.installmentId());
            var payment = new Payment();
            payment.setInstallment(installment);
            payment.setTransactionReference(referenceGenerator.nextReference());
            payment.setAmountPaid(allocation.totalCollected());
            payment.setPenaltyAmount(allocation.penaltyApplied());
            payment.setPaymentMethod(request.paymentMethod().name());
            payment.setPaymentDate(businessDate);
            payment.setCreatedAt(processingInstant);
            payments.add(payment);

            installment.setPaidAmount(allocation.premiumPaidAfter());
            installment.setPaymentStatus(allocation.statusAfter().name());
            totalCollected = totalCollected.add(payment.getAmountPaid());
            receipts.add(new PaymentAllocationResponse(installment.getInstallmentNumber(),
                    installment.getInstallmentId(), payment.getTransactionReference(), payment.getAmountPaid(),
                    allocation.premiumApplied(), payment.getPenaltyAmount(), allocation.premiumPaidAfter(),
                    allocation.outstandingPremiumAfter(), allocation.statusAfter()));
        }
        paymentRepository.saveAllAndFlush(payments);
        return new PaymentSubmissionResponse(policy.getPolicyNumber(), businessDate, processingInstant,
                request.paymentMethod(), totalCollected, status, List.copyOf(receipts));
    }

    private PaymentCalculator.PaymentPlan allocate(List<InstallmentSnapshot> snapshots, BigDecimal amount,
            LocalDate businessDate) {
        try {
            return calculator.allocate(snapshots, amount, businessDate);
        } catch (PaymentCalculator.Rejection exception) {
            HttpStatus status = switch (exception.reason()) {
                case INVALID_SELECTION, INVALID_AMOUNT -> HttpStatus.BAD_REQUEST;
                case ALREADY_PAID -> HttpStatus.CONFLICT;
                case OVERPAYMENT, INSUFFICIENT_PENALTY -> HttpStatus.UNPROCESSABLE_ENTITY;
            };
            throw new ResponseStatusException(status, exception.getMessage(), exception);
        }
    }

    private Policy findOwnedPolicy(String policyNumber, UUID customerId) {
        if (policyNumber.isBlank() || policyNumber.codePoints().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a valid policy number.");
        }
        return policyRepository.findByPolicyNumberAndCustomer_CustomerId(policyNumber.strip(), customerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Policy not found."));
    }

    private List<InstallmentRead> readSchedule(UUID policyId, UUID customerId, LocalDate businessDate) {
        var installments = installmentRepository.findSchedule(policyId, customerId);
        if (installments.isEmpty()) {
            return List.of();
        }
        var priorLatePayments = findPriorLatePayments(policyId, customerId, installments);

        return installments.stream().map(installment -> {
            var snapshot = snapshot(installment, priorLatePayments);
            var balance = calculator.balance(snapshot, businessDate);
            var response = new PremiumInstallmentResponse(snapshot.installmentNumber(), snapshot.scheduledAmount(),
                    snapshot.dueDate(), snapshot.gracePeriodEndDate(), balance.effectiveStatus(),
                    balance.outstandingPremium(), balance.applicablePenalty());
            return new InstallmentRead(response, snapshot.premiumPaid());
        }).toList();
    }

    private Set<UUID> findPriorLatePayments(UUID policyId, UUID customerId, List<PremiumInstallment> installments) {
        if (installments.isEmpty()) {
            return Set.of();
        }
        var installmentIds = installments.stream().map(PremiumInstallment::getInstallmentId).toList();
        return paymentRepository.findInstallmentIdsWithLatePayments(policyId, customerId, installmentIds);
    }

    private InstallmentSnapshot snapshot(PremiumInstallment installment, Set<UUID> priorLatePayments) {
        return new InstallmentSnapshot(installment.getInstallmentId(), installment.getInstallmentNumber(),
                installment.getDueDate(), installment.getGracePeriodEndDate(), installment.getScheduledAmount(),
                installment.getPaidAmount(), priorLatePayments.contains(installment.getInstallmentId()));
    }

    private record InstallmentRead(PremiumInstallmentResponse response, BigDecimal premiumPaid) {
    }
}
