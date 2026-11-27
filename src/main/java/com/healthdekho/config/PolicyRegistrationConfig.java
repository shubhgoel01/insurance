package com.healthdekho.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PolicyRegistrationConfig {

    @Bean
    Clock policyRegistrationClock() {
        return Clock.systemDefaultZone();
    }
}
