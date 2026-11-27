package com.healthdekho.service.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.healthdekho.dto.request.RecommendationInputRequest;
import com.healthdekho.entity.Customer;
import com.healthdekho.exception.BadRequestException;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.repository.InsuranceProductRepository;

@ExtendWith(MockitoExtension.class)
class RecommendationInputServiceTests {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-27T12:00:00Z"), ZoneOffset.UTC);

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private InsuranceProductRepository productRepository;

    private final UUID customerId = UUID.randomUUID();
    private RecommendationInputService service;

    @BeforeEach
    void prepareService() {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(customerId, null, List.of()));
        SecurityContextHolder.setContext(context);
        service = new RecommendationInputService(customerRepository, productRepository, CLOCK);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void usesAuthenticatedProfileDobWhenInputsAreOmitted() {
        var customer = new Customer();
        customer.setDateOfBirth(LocalDate.of(1990, 11, 28));
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(productRepository.findAvailableForCustomer(customerId)).thenReturn(List.of());

        var prepared = service.prepare(new RecommendationInputRequest(null, null, null, null));

        assertThat(prepared.customerId()).isEqualTo(customerId);
        assertThat(prepared.calculatedAge()).isEqualTo(35);
        assertThat(prepared.insuranceGoals()).isNull();
        assertThat(prepared.preferredTermMonths()).isNull();
        assertThat(prepared.preferredInsuranceType()).isNull();
        assertThat(prepared.eligibleProducts()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"1990-11-28, 35", "1990-11-27, 36", "1990-11-26, 36", "2026-11-27, 0"})
    void usesSuppliedDobAndCountsCompletedYears(String dob, int age) {
        when(productRepository.findAvailableForCustomer(customerId)).thenReturn(List.of());
        var prepared = service.prepare(new RecommendationInputRequest(LocalDate.parse(dob), "Family cover", 18,
                "Custom insurance type"));

        assertThat(prepared.calculatedAge()).isEqualTo(age);
        assertThat(prepared.insuranceGoals()).isEqualTo("Family cover");
        assertThat(prepared.preferredTermMonths()).isEqualTo(18);
        assertThat(prepared.preferredInsuranceType()).isEqualTo("Custom insurance type");
        verifyNoInteractions(customerRepository);
    }

    @Test
    void rejectsFutureDobBeforeReadingAnyProducts() {
        assertThatThrownBy(() -> service.prepare(new RecommendationInputRequest(
                LocalDate.of(2026, 11, 28), null, null, null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Date of birth cannot be in the future.");
        verifyNoInteractions(customerRepository, productRepository);
    }

    @Test
    void rejectsAnUnauthenticatedUuidPrincipal() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.unauthenticated(customerId, null));
        assertThatThrownBy(() -> service.prepare(new RecommendationInputRequest(null, null, null, null)))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        verifyNoInteractions(customerRepository, productRepository);
    }
}
