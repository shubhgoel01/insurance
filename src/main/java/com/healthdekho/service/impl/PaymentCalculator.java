package com.healthdekho.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.healthdekho.enums.PaymentStatus;
import com.healthdekho.enums.PolicyPaymentStatus;

final class PaymentCalculator {

    private static final BigDecimal PENALTY_RATE = new BigDecimal("0.10");
    private static final BigDecimal ZERO_AMOUNT = new BigDecimal("0.00");

    InstallmentBalance balance(InstallmentSnapshot installment, LocalDate businessDate) {
        BigDecimal outstanding = installment.scheduledAmount().subtract(installment.premiumPaid());
        if (installment.premiumPaid().signum() < 0 || outstanding.signum() < 0) {
            throw new IllegalArgumentException("Invalid installment premium balance");
        }

        PaymentStatus status = installmentStatus(outstanding, installment.premiumPaid(),
                businessDate.isAfter(installment.gracePeriodEndDate()));
        BigDecimal penalty = status == PaymentStatus.OVERDUE && !installment.hasPriorLatePayment()
                ? outstanding.multiply(PENALTY_RATE).setScale(2, RoundingMode.HALF_UP)
                : ZERO_AMOUNT;
        return new InstallmentBalance(installment.installmentId(), YearMonth.from(installment.dueDate()),
                outstanding, penalty, status);
    }

    BigDecimal totalPayable(List<InstallmentSnapshot> selected, LocalDate businessDate) {
        return sumPayable(validateSelection(selected, businessDate));
    }

    PaymentPlan allocate(List<InstallmentSnapshot> selected, BigDecimal amount, LocalDate businessDate) {
        List<InstallmentSnapshot> ordered = selected.stream()
                .sorted(Comparator.comparing(InstallmentSnapshot::dueDate)
                        .thenComparingInt(InstallmentSnapshot::installmentNumber))
                .toList();
        List<InstallmentBalance> balances = validateSelection(ordered, businessDate);

        if (amount.signum() <= 0 || amount.scale() > 2) {
            throw new Rejection(RejectionReason.INVALID_AMOUNT,
                    "Payment amount must be positive with at most two decimal places");
        }
        if (amount.compareTo(sumPayable(balances)) > 0) {
            throw new Rejection(RejectionReason.OVERPAYMENT, "Payment amount exceeds the total payable");
        }

        List<PaymentAllocation> allocations = new ArrayList<>();
        BigDecimal remaining = amount;
        for (int index = 0; index < ordered.size() && remaining.signum() > 0; index++) {
            InstallmentBalance balance = balances.get(index);
            BigDecimal penalty = balance.applicablePenalty();
            if (remaining.compareTo(penalty) < 0) {
                throw new Rejection(RejectionReason.INSUFFICIENT_PENALTY,
                        "Remaining amount cannot cover the next installment penalty");
            }

            BigDecimal premium = remaining.subtract(penalty).min(balance.outstandingPremium());
            BigDecimal outstandingAfter = balance.outstandingPremium().subtract(premium);
            BigDecimal paidAfter = ordered.get(index).premiumPaid().add(premium);
            PaymentStatus statusAfter = installmentStatus(outstandingAfter, paidAfter,
                    balance.effectiveStatus() == PaymentStatus.OVERDUE);
            PaymentAllocation allocation = new PaymentAllocation(balance.installmentId(), premium, penalty,
                    paidAfter, outstandingAfter, statusAfter);
            allocations.add(allocation);
            remaining = remaining.subtract(allocation.totalCollected());
        }
        return new PaymentPlan(allocations);
    }

    PolicyPaymentStatus derivePolicyPaymentStatus(List<PaymentStatus> schedule) {
        if (!schedule.isEmpty() && schedule.stream().allMatch(status -> status == PaymentStatus.PAID)) {
            return PolicyPaymentStatus.FULLY_PAID;
        }
        if (schedule.contains(PaymentStatus.OVERDUE)) {
            return PolicyPaymentStatus.OVERDUE;
        }
        if (schedule.contains(PaymentStatus.PARTIALLY_PAID)) {
            return PolicyPaymentStatus.PARTIALLY_PAID;
        }
        return PolicyPaymentStatus.UNPAID;
    }

    private List<InstallmentBalance> validateSelection(List<InstallmentSnapshot> selected, LocalDate businessDate) {
        if (selected.isEmpty()) {
            throw new Rejection(RejectionReason.INVALID_SELECTION, "Select at least one installment");
        }
        Set<UUID> installmentIds = new HashSet<>();
        List<InstallmentBalance> balances = new ArrayList<>();
        for (InstallmentSnapshot installment : selected) {
            if (!installmentIds.add(installment.installmentId())) {
                throw new Rejection(RejectionReason.INVALID_SELECTION, "An installment can only be selected once");
            }
            InstallmentBalance balance = balance(installment, businessDate);
            balances.add(switch (balance.effectiveStatus()) {
                case PENDING, PARTIALLY_PAID, OVERDUE -> balance;
                case PAID -> throw new Rejection(RejectionReason.ALREADY_PAID,
                        "A fully paid installment cannot be selected");
            });
        }
        return balances;
    }

    private BigDecimal sumPayable(List<InstallmentBalance> balances) {
        return balances.stream()
                .map(balance -> balance.outstandingPremium().add(balance.applicablePenalty()))
                .reduce(ZERO_AMOUNT, BigDecimal::add);
    }

    private PaymentStatus installmentStatus(BigDecimal outstanding, BigDecimal paid, boolean pastGracePeriod) {
        if (outstanding.signum() == 0) {
            return PaymentStatus.PAID;
        }
        if (pastGracePeriod) {
            return PaymentStatus.OVERDUE;
        }
        return paid.signum() > 0 ? PaymentStatus.PARTIALLY_PAID : PaymentStatus.PENDING;
    }

    enum RejectionReason {
        INVALID_SELECTION, INVALID_AMOUNT, ALREADY_PAID, OVERPAYMENT, INSUFFICIENT_PENALTY
    }

    static final class Rejection extends IllegalArgumentException {

        private final RejectionReason reason;

        Rejection(RejectionReason reason, String message) {
            super(message);
            this.reason = reason;
        }

        RejectionReason reason() {
            return reason;
        }
    }

    record InstallmentSnapshot(UUID installmentId, int installmentNumber, LocalDate dueDate,
            LocalDate gracePeriodEndDate, BigDecimal scheduledAmount, BigDecimal premiumPaid,
            boolean hasPriorLatePayment) {
    }

    record InstallmentBalance(UUID installmentId, YearMonth premiumPeriod, BigDecimal outstandingPremium,
            BigDecimal applicablePenalty, PaymentStatus effectiveStatus) {
    }

    record PaymentAllocation(UUID installmentId, BigDecimal premiumApplied, BigDecimal penaltyApplied,
            BigDecimal premiumPaidAfter, BigDecimal outstandingPremiumAfter, PaymentStatus statusAfter) {

        BigDecimal totalCollected() {
            return premiumApplied.add(penaltyApplied);
        }
    }

    record PaymentPlan(List<PaymentAllocation> allocations) {

        PaymentPlan {
            allocations = List.copyOf(allocations);
        }
    }
}
