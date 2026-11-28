package com.healthdekho.service.impl;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.util.StringUtils;

import lombok.extern.slf4j.Slf4j;

@Configuration(proxyBeanMethods = false)
@Slf4j
class PaymentReadConfiguration {

    @Bean
    PaymentCalculator paymentCalculator() {
        return new PaymentCalculator();
    }

    @Bean
    PaymentBusinessTime paymentBusinessTime(Environment environment) {
        Clock clock = Clock.systemUTC();
        if (environment.acceptsProfiles(Profiles.of("dev & !prod"))) {
            String value = environment.getProperty("healthdekho.payment.override.date");
            if (StringUtils.hasText(value)) {
                LocalDate date = LocalDate.parse(value.strip());
                var businessTime = new PaymentBusinessTime(clock, date);
                log.warn("Development payment business date set to {}. Payment submissions are disabled.", date);
                return businessTime;
            }
        }
        return new PaymentBusinessTime(clock);
    }
}
