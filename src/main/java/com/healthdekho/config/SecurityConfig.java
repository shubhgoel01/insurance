package com.healthdekho.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.security.CustomUserDetailsService;
import com.healthdekho.security.JwtAuthenticationFilter;
import com.healthdekho.security.JwtService;

import jakarta.servlet.DispatcherType;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService,
            CustomerRepository customerRepository, ObjectMapper objectMapper) throws Exception {
        RequestMatcher registration = PathPatternRequestMatcher.withDefaults()
                .matcher(HttpMethod.POST, "/api/auth/register");
        RequestMatcher login = PathPatternRequestMatcher.withDefaults()
                .matcher(HttpMethod.POST, "/api/auth/login");
        RequestMatcher policyRegistration = PathPatternRequestMatcher.withDefaults()
                .matcher(HttpMethod.POST, "/api/policies");
        RequestMatcher publicAuthEndpoints = new OrRequestMatcher(registration, login);
        AuthenticationEntryPoint bearerChallenge = (request, response, exception) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
        };

        return http
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(bearerChallenge))
                .addFilterBefore(new JwtAuthenticationFilter(jwtService, customerRepository,
                        publicAuthEndpoints, bearerChallenge, policyRegistration, objectMapper),
                        AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(publicAuthEndpoints).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/policies", "/api/products/available", "/api/customers/me")
                                .authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/payments/history").authenticated()
                        .requestMatchers(HttpMethod.GET,
                                "/api/policies/by-number/{policyNumber}",
                                "/api/policies/by-number/{policyNumber}/installments",
                                "/api/policies/by-number/{policyNumber}/payments").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/policies/by-number/{policyNumber}/payments")
                                .authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/recommendations").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/recommendations", "/api/recommendations/{requestId}")
                                .authenticated()
                        .requestMatchers(policyRegistration).authenticated()
                        .anyRequest().denyAll())
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    DaoAuthenticationProvider customerAuthenticationProvider(CustomUserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    @Bean
    AuthenticationManager authenticationManager(DaoAuthenticationProvider customerAuthenticationProvider) {
        return new ProviderManager(customerAuthenticationProvider);
    }
}
