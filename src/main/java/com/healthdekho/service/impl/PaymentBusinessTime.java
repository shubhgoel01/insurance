package com.healthdekho.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

final class PaymentBusinessTime {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final Clock clock;
    private final LocalDate overrideDate;

    PaymentBusinessTime(Clock clock) {
        this(clock, null);
    }

    PaymentBusinessTime(Clock clock, LocalDate overrideDate) {
        this.clock = clock;
        if (overrideDate != null && overrideDate.isBefore(LocalDate.now(clock.withZone(BUSINESS_ZONE)))) {
            throw new IllegalArgumentException("The payment business date override must be today or later in Asia/Kolkata.");
        }
        this.overrideDate = overrideDate;
    }

    boolean isOverrideActive() {
        return overrideDate != null;
    }

    CapturedTime capture() {
        Instant processingInstant = clock.instant();
        LocalDate date = isOverrideActive() ? overrideDate : processingInstant.atZone(BUSINESS_ZONE).toLocalDate();
        return new CapturedTime(processingInstant, date);
    }

    record CapturedTime(Instant processingInstant, LocalDate businessDate) {
    }
}
