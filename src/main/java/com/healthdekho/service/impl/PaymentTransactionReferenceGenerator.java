package com.healthdekho.service.impl;

import java.util.UUID;

import org.springframework.stereotype.Component;

@Component
class PaymentTransactionReferenceGenerator {

    String nextReference() {
        return "HDP-PAY-" + UUID.randomUUID();
    }
}
