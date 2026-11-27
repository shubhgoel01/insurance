package com.healthdekho.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.healthdekho.enums.PaymentStatus;
import com.healthdekho.enums.PolicyPaymentStatus;
import com.healthdekho.service.impl.PaymentCalculator.InstallmentSnapshot;
import com.healthdekho.service.impl.PaymentCalculator.PaymentAllocation;
import com.healthdekho.service.impl.PaymentCalculator.PaymentPlan;

class PaymentCalculatorTests {

    private static final LocalDate DUE = LocalDate.of(2026, 11, 30);
    private static final LocalDate GRACE_END = DUE.plusMonths(1);
    private static final LocalDate LATE = GRACE_END.plusDays(1);

    private final PaymentCalculator calculator = new PaymentCalculator();

    @Test
    void calculatesOutstandingAndPremiumPeriodFromTheInstallment() {
        var balance = calculator.balance(installment(1, DUE, "100.10", "34.23", false), LATE);

        assertThat(balance.outstandingPremium()).isEqualByComparingTo("65.87");
        assertThat(balance.applicablePenalty()).isEqualByComparingTo("6.59");
        assertThat(balance.premiumPeriod()).isEqualTo(YearMonth.of(2026, 11));
    }

    @Test
    void allowsRepeatedPartialPremiumPaymentsWithExactDecimalArithmetic() {
        var initial = installment(1, DUE, "0.30", "0.00", false);
        var first = allocate(initial, "0.10", DUE);
        assertAmounts(first, "0.10", "0.00", "0.10", "0.20", PaymentStatus.PARTIALLY_PAID);

        var updated = new InstallmentSnapshot(initial.installmentId(), 1, DUE, GRACE_END,
                initial.scheduledAmount(), first.premiumPaidAfter(), false);
        assertAmounts(allocate(updated, "0.20", DUE), "0.20", "0.00", "0.30", "0.00", PaymentStatus.PAID);
    }

    @Test
    void earlyFullPaymentIsImmediatelyPaidWithoutChangingTheSnapshot() {
        var initial = installment(1, DUE, "100.00", "0.00", false);

        assertAmounts(allocate(initial, "100.00", DUE.minusDays(1)), "100.00", "0.00",
                "100.00", "0.00", PaymentStatus.PAID);
        assertThat(initial.dueDate()).isEqualTo(DUE);
        assertThat(initial.gracePeriodEndDate()).isEqualTo(GRACE_END);
        assertThat(initial.premiumPaid()).isEqualByComparingTo("0.00");
    }

    @Test
    void penaltyStartsOnlyAfterGraceAndTheRoundedValueIsUsedForQuoteAndAllocation() {
        var initial = installment(1, DUE, "10.05", "0.00", false);

        for (LocalDate date : List.of(DUE.minusDays(1), GRACE_END)) {
            var balance = calculator.balance(initial, date);
            assertThat(balance.applicablePenalty()).isEqualByComparingTo("0.00");
            assertThat(balance.effectiveStatus()).isEqualTo(PaymentStatus.PENDING);
        }
        assertThat(calculator.balance(initial, LATE).applicablePenalty()).isEqualTo(money("1.01"));
        assertThat(calculator.totalPayable(List.of(initial), LATE)).isEqualTo(money("11.06"));
        assertThatIllegalArgumentException().isThrownBy(() -> allocate(initial, "1.00", LATE))
                .withMessageContaining("penalty");
        assertAmounts(allocate(initial, "11.06", LATE), "10.05", "1.01", "10.05", "0.00", PaymentStatus.PAID);
    }

    @Test
    void priorLatePaymentSuppressesPenaltyIncludingWhenItsPenaltyRoundedToZero() {
        var initial = installment(1, DUE, "0.05", "0.01", false);
        var first = allocate(initial, "0.01", LATE);
        assertAmounts(first, "0.01", "0.00", "0.02", "0.03", PaymentStatus.OVERDUE);

        var updated = new InstallmentSnapshot(initial.installmentId(), 1, DUE, GRACE_END,
                initial.scheduledAmount(), first.premiumPaidAfter(), true);
        assertAmounts(allocate(updated, "0.03", LATE), "0.03", "0.00", "0.05", "0.00", PaymentStatus.PAID);

        // Evidence from persistence does not carry the prior penalty amount.
        var priorLate = installment(2, DUE, "100.00", "20.00", true);
        assertAmounts(allocate(priorLate, "30.00", LATE), "30.00", "0.00", "50.00", "50.00", PaymentStatus.OVERDUE);
    }

    @Test
    void latePenaltyOnlyAndLatePartialPaymentsRemainOverdue() {
        var initial = installment(1, DUE, "100.00", "20.00", false);
        assertThat(calculator.balance(initial, GRACE_END).effectiveStatus()).isEqualTo(PaymentStatus.PARTIALLY_PAID);
        assertThat(calculator.balance(initial, LATE).effectiveStatus()).isEqualTo(PaymentStatus.OVERDUE);

        var penaltyOnly = allocate(initial, "8.00", LATE);
        assertAmounts(penaltyOnly, "0.00", "8.00", "20.00", "80.00", PaymentStatus.OVERDUE);
        var partial = allocate(initial, "38.00", LATE);
        assertAmounts(partial, "30.00", "8.00", "50.00", "50.00", PaymentStatus.OVERDUE);
        assertThat(partial.totalCollected()).isEqualByComparingTo("38.00");
    }

    @Test
    void aFullyPaidInstallmentRemainsPaidAsTimeAdvances() {
        var paid = installment(1, DUE, "100.00", "100.00", false);

        assertThat(calculator.balance(paid, DUE.minusDays(1)).effectiveStatus()).isEqualTo(PaymentStatus.PAID);
        var lateBalance = calculator.balance(paid, LATE);
        assertThat(lateBalance.effectiveStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(lateBalance.applicablePenalty()).isEqualByComparingTo("0.00");
    }

    @Test
    void acceptsPendingFuturePartiallyPaidAndOverdueSelections() {
        var overdue = installment(1, DUE.minusMonths(2), "50.00", "0.00", false);
        var partial = installment(2, DUE.minusDays(1), "20.00", "10.00", false);
        var pending = installment(3, DUE, "30.00", "0.00", false);
        var future = installment(4, DUE.plusMonths(1), "10.00", "0.00", false);
        var selected = List.of(future, pending, overdue, partial);

        assertThat(calculator.totalPayable(selected, DUE)).isEqualByComparingTo("105.00");
        assertThat(calculator.allocate(selected, money("105.00"), DUE).allocations())
                .extracting(PaymentAllocation::statusAfter)
                .containsExactly(PaymentStatus.PAID, PaymentStatus.PAID, PaymentStatus.PAID, PaymentStatus.PAID);
    }

    @Test
    void validatesLaterPaidInstallmentEvenWhenTheEarlierInstallmentWouldExhaustPayment() {
        var earlier = installment(1, DUE, "10.00", "0.00", false);
        var paid = installment(2, DUE.plusDays(1), "20.00", "20.00", false);
        var selected = List.of(earlier, paid);

        assertThatIllegalArgumentException().isThrownBy(() -> calculator.totalPayable(selected, DUE))
                .withMessageContaining("fully paid");
        assertThatIllegalArgumentException().isThrownBy(() -> calculator.allocate(selected, money("10.00"), DUE))
                .withMessageContaining("fully paid");
    }

    @Test
    void rejectsInvalidBalanceInSelectionBeforeCheckingPaymentAmount() {
        var earlier = installment(1, DUE, "10.00", "0.00", false);
        var invalid = installment(2, DUE.plusDays(1), "20.00", "21.00", false);
        var selected = List.of(earlier, invalid);

        assertThatIllegalArgumentException().isThrownBy(() -> calculator.totalPayable(selected, DUE))
                .withMessageContaining("balance");
        assertThatIllegalArgumentException().isThrownBy(() -> calculator.allocate(selected, money("0.00"), DUE))
                .withMessageContaining("balance");
    }

    @Test
    void rejectsDuplicateAndEmptySelections() {
        var initial = installment(1, DUE, "10.00", "0.00", false);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> calculator.totalPayable(List.of(initial, initial), DUE)).withMessageContaining("once");
        assertThatIllegalArgumentException().isThrownBy(() -> calculator.totalPayable(List.of(), DUE))
                .withMessageContaining("at least one");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.00", "-1.00", "0.001", "1.000"})
    void rejectsNonpositiveAmountsAndMoreThanTwoFractionalDigits(String amount) {
        var initial = installment(1, DUE, "10.00", "0.00", false);
        assertThatIllegalArgumentException().isThrownBy(() -> allocate(initial, amount, DUE))
                .withMessageContaining("at most two decimal places");
    }

    @Test
    void rejectsOverpaymentByOnePaisaRelativeToSelectedInstallments() {
        var initial = installment(1, DUE, "10.05", "0.00", false);
        assertThatIllegalArgumentException().isThrownBy(() -> allocate(initial, "11.07", LATE))
                .withMessageContaining("total payable");
    }

    @Test
    void allocatesByDueDateThenInstallmentNumberWithoutReorderingTheInput() {
        var first = installment(3, DUE.minusDays(1), "10.00", "0.00", false);
        var second = installment(1, DUE, "20.00", "0.00", false);
        var third = installment(2, DUE, "30.00", "0.00", false);
        var selected = new ArrayList<>(List.of(third, second, first));
        var plan = calculator.allocate(selected, money("45.00"), DUE);

        assertThat(plan.allocations()).extracting(PaymentAllocation::installmentId)
                .containsExactly(first.installmentId(), second.installmentId(), third.installmentId());
        assertAmounts(plan.allocations().get(2), "15.00", "0.00", "15.00", "15.00", PaymentStatus.PARTIALLY_PAID);
        assertThat(selected).containsExactly(third, second, first);
        assertThat(third.premiumPaid()).isEqualByComparingTo("0.00");
    }

    @Test
    void rejectsRemainderBelowNextPenaltyWithoutChangingAnySnapshot() {
        var earlier = installment(1, DUE.minusDays(1), "100.00", "0.00", true);
        var later = installment(2, DUE, "200.00", "0.00", false);
        var selected = List.of(later, earlier);

        assertThatIllegalArgumentException().isThrownBy(() -> calculator.allocate(selected, money("119.99"), LATE))
                .withMessageContaining("next installment penalty");
        assertThat(earlier.premiumPaid()).isEqualByComparingTo("0.00");
        assertThat(later.premiumPaid()).isEqualByComparingTo("0.00");

        var plan = calculator.allocate(selected, money("130.00"), LATE);
        assertAmounts(plan.allocations().getFirst(), "100.00", "0.00", "100.00", "0.00", PaymentStatus.PAID);
        assertAmounts(plan.allocations().getLast(), "10.00", "20.00", "10.00", "190.00", PaymentStatus.OVERDUE);
    }

    @Test
    void zeroRemainderLeavesLaterEligibleInstallmentUntouched() {
        var earlier = installment(1, DUE.minusDays(1), "100.00", "0.00", true);
        var later = installment(2, DUE, "200.00", "0.00", false);
        var plan = calculator.allocate(List.of(later, earlier), money("100.00"), LATE);

        assertThat(plan.allocations()).extracting(PaymentAllocation::installmentId).containsExactly(earlier.installmentId());
        assertThat(later.premiumPaid()).isEqualByComparingTo("0.00");
    }

    @Test
    void paymentPlanDefensivelyCopiesItsAllocations() {
        var initial = installment(1, DUE, "10.00", "0.00", false);
        var allocations = new ArrayList<>(List.of(allocate(initial, "10.00", DUE)));
        var plan = new PaymentPlan(allocations);
        allocations.clear();

        assertThat(plan.allocations()).hasSize(1);
        assertThatThrownBy(() -> plan.allocations().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void derivesPolicyStatusInPriorityOrderFromTheCompleteSchedule() {
        assertPolicyStatus(PolicyPaymentStatus.FULLY_PAID, PaymentStatus.PAID, PaymentStatus.PAID);
        assertPolicyStatus(PolicyPaymentStatus.OVERDUE, PaymentStatus.PARTIALLY_PAID, PaymentStatus.OVERDUE);
        assertPolicyStatus(PolicyPaymentStatus.PARTIALLY_PAID, PaymentStatus.PENDING, PaymentStatus.PARTIALLY_PAID);
        assertPolicyStatus(PolicyPaymentStatus.UNPAID, PaymentStatus.PENDING, PaymentStatus.PENDING);
        assertPolicyStatus(PolicyPaymentStatus.UNPAID, PaymentStatus.PAID, PaymentStatus.PENDING);
        assertPolicyStatus(PolicyPaymentStatus.UNPAID);
    }

    @Test
    void unselectedOverdueInstallmentStillDeterminesPolicyStatus() {
        var selected = installment(2, DUE, "10.00", "0.00", false);
        var unselected = installment(1, DUE.minusMonths(2), "20.00", "0.00", false);
        var allocation = allocate(selected, "10.00", DUE);
        var unselectedStatus = calculator.balance(unselected, DUE).effectiveStatus();

        assertPolicyStatus(PolicyPaymentStatus.OVERDUE, allocation.statusAfter(), unselectedStatus);
    }

    private void assertPolicyStatus(PolicyPaymentStatus expected, PaymentStatus... statuses) {
        assertThat(calculator.derivePolicyPaymentStatus(List.of(statuses))).isEqualTo(expected);
    }

    private PaymentAllocation allocate(InstallmentSnapshot installment, String amount, LocalDate date) {
        return calculator.allocate(List.of(installment), money(amount), date).allocations().getFirst();
    }

    private static InstallmentSnapshot installment(int number, LocalDate due, String scheduled, String paid,
            boolean priorLate) {
        return new InstallmentSnapshot(UUID.randomUUID(), number, due, due.plusMonths(1), money(scheduled),
                money(paid), priorLate);
    }

    private static void assertAmounts(PaymentAllocation allocation, String premium, String penalty, String paid,
            String outstanding, PaymentStatus status) {
        assertThat(allocation.premiumApplied()).isEqualByComparingTo(premium);
        assertThat(allocation.penaltyApplied()).isEqualByComparingTo(penalty);
        assertThat(allocation.premiumPaidAfter()).isEqualByComparingTo(paid);
        assertThat(allocation.outstandingPremiumAfter()).isEqualByComparingTo(outstanding);
        assertThat(allocation.statusAfter()).isEqualTo(status);
    }

    private static BigDecimal money(String amount) {
        return new BigDecimal(amount);
    }
}
