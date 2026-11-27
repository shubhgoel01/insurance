package com.healthdekho.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.healthdekho.enums.PaymentStatus;
import com.healthdekho.service.impl.PaymentCalculator.InstallmentSnapshot;

class PaymentBusinessTimeTests {

    @ParameterizedTest
    @CsvSource({"2026-11-26T18:29:59.999999999Z,2026-11-26", "2026-11-26T18:30:00Z,2026-11-27",
            "2026-11-26T18:30:00.000000001Z,2026-11-27"})
    void derivesTheKolkataDateAcrossMidnightRegardlessOfTheClockZone(String timestamp, String expectedDate) {
        Instant instant = Instant.parse(timestamp);
        var time = new PaymentBusinessTime(Clock.fixed(instant, ZoneOffset.UTC)).capture();

        assertThat(time.processingInstant()).isEqualTo(instant);
        assertThat(time.businessDate()).isEqualTo(LocalDate.parse(expectedDate));
    }

    @Test
    void capturesOneInstantAndReusesThatBusinessDateForTheWholeCalculation() {
        Clock clock = mock(Clock.class);
        when(clock.instant()).thenReturn(Instant.parse("2026-11-26T18:29:59Z"), Instant.parse("2026-11-26T18:30:00Z"));
        var time = new PaymentBusinessTime(clock).capture();
        var installment = new InstallmentSnapshot(UUID.randomUUID(), 1, LocalDate.of(2026, 10, 26),
                LocalDate.of(2026, 11, 26), new BigDecimal("10.00"), new BigDecimal("0.00"), false);
        var selected = List.of(installment);
        var calculator = new PaymentCalculator();

        assertThat(calculator.balance(installment, time.businessDate()).premiumPeriod()).isEqualTo(YearMonth.of(2026, 10));
        assertThat(calculator.totalPayable(selected, time.businessDate())).isEqualByComparingTo("10.00");
        var allocation = calculator.allocate(selected, new BigDecimal("10.00"), time.businessDate()).allocations().getFirst();
        assertThat(allocation.statusAfter()).isEqualTo(PaymentStatus.PAID);
        assertThat(allocation.penaltyApplied()).isEqualByComparingTo("0.00");
        verify(clock, times(1)).instant();
    }
}
