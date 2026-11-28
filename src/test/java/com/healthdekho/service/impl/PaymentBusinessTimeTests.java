package com.healthdekho.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;

import com.healthdekho.enums.PaymentStatus;
import com.healthdekho.service.impl.PaymentCalculator.InstallmentSnapshot;

class PaymentBusinessTimeTests {

    private static final String OVERRIDE = "healthdekho.payment.override.date";

    @Test
    void devEnablesTodayOrFutureOverrideWhileKeepingTheRealProcessingInstant() {
        LocalDate realDate = new PaymentBusinessTime(Clock.systemUTC()).capture().businessDate();
        LocalDate simulatedDate = realDate.plusDays(30);
        var environment = new MockEnvironment().withProperty(OVERRIDE, simulatedDate.toString());
        environment.setActiveProfiles("dev");

        Instant before = Instant.now();
        var businessTime = new PaymentReadConfiguration().paymentBusinessTime(environment);
        var time = businessTime.capture();

        assertThat(businessTime.isOverrideActive()).isTrue();
        assertThat(time.businessDate()).isEqualTo(simulatedDate);
        assertThat(time.processingInstant()).isBetween(before, Instant.now());
        assertThat(new PaymentBusinessTime(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), LocalDate.of(1970, 1, 1))
                .isOverrideActive()).isTrue();
    }

    @Test
    void productionTakesPrecedenceAndOtherProfilesIgnoreOverrideConfiguration() {
        var environment = new MockEnvironment().withProperty(OVERRIDE, "deliberately-invalid");
        var configuration = new PaymentReadConfiguration();

        assertThat(configuration.paymentBusinessTime(environment).isOverrideActive()).isFalse();
        environment.setActiveProfiles("prod");
        assertThat(configuration.paymentBusinessTime(environment).isOverrideActive()).isFalse();
        environment.setActiveProfiles("dev", "prod");
        var businessTime = configuration.paymentBusinessTime(environment);
        var time = businessTime.capture();
        assertThat(businessTime.isOverrideActive()).isFalse();
        assertThat(time.businessDate()).isEqualTo(time.processingInstant().atZone(ZoneId.of("Asia/Kolkata")).toLocalDate());
    }

    @Test
    void devRejectsInvalidAndPastDatesAndUsesRealTimeWhenUnset() {
        var environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        var configuration = new PaymentReadConfiguration();

        assertThat(configuration.paymentBusinessTime(environment).isOverrideActive()).isFalse();
        environment.setProperty(OVERRIDE, "not-a-date");
        assertThatThrownBy(() -> configuration.paymentBusinessTime(environment)).isInstanceOf(DateTimeParseException.class);
        environment.setProperty(OVERRIDE, "2000-01-01");
        assertThatThrownBy(() -> configuration.paymentBusinessTime(environment)).isInstanceOf(IllegalArgumentException.class);
    }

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
