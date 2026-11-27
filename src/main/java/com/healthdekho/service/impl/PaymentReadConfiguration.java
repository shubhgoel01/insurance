package com.healthdekho.service.impl;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class PaymentReadConfiguration {

    @Bean
    PaymentCalculator paymentCalculator() {
        return new PaymentCalculator();
    }

    @Bean
    PaymentBusinessTime paymentBusinessTime() {
        return new PaymentBusinessTime(Clock.systemUTC());
    }
}
