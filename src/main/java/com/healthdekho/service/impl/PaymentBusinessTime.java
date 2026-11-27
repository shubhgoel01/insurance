package com.healthdekho.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

final class PaymentBusinessTime {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final Clock clock;

    PaymentBusinessTime(Clock clock) {
        this.clock = clock;
    }

    CapturedTime capture() {
        Instant processingInstant = clock.instant();
        return new CapturedTime(processingInstant, processingInstant.atZone(BUSINESS_ZONE).toLocalDate());
    }

    record CapturedTime(Instant processingInstant, LocalDate businessDate) {
    }
}
