package com.healthdekho.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PolicyRegistrationConfig {

    @Bean
    Clock policyRegistrationClock() {
        return Clock.system(ZoneId.of("Asia/Kolkata"));
    }
}
