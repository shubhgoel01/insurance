package com.healthdekho.service.impl;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.healthdekho.dto.request.CustomerRegistrationRequest;
import com.healthdekho.dto.request.LoginRequest;
import com.healthdekho.dto.response.AuthResponse;
import com.healthdekho.dto.response.CustomerRegistrationResponse;
import com.healthdekho.entity.Customer;
import com.healthdekho.exception.BadRequestException;
import com.healthdekho.exception.DuplicateCustomerEmailException;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.security.CustomUserDetailsService.CustomerPrincipal;
import com.healthdekho.security.JwtService;
import com.healthdekho.service.AuthService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private static final int BCRYPT_MAX_PASSWORD_BYTES = 72;
    private static final String CUSTOMER_EMAIL_CONSTRAINT = "customer_email_key";

    private final CustomerRepository customerRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    @Override
    public CustomerRegistrationResponse register(CustomerRegistrationRequest request) {
        if (customerRepository.existsByEmail(request.getEmail())) {
            throw new DuplicateCustomerEmailException();
        }

        String password = request.getPassword();
        validatePasswordLength(password);
        String passwordHash = passwordEncoder.encode(password);
        Instant now = Instant.now();

        Customer customer = new Customer();
        customer.setFullName(request.getFullName());
        customer.setEmail(request.getEmail());
        customer.setPasswordHash(passwordHash);
        customer.setDateOfBirth(request.getDateOfBirth());
        customer.setPhone(request.getPhone());
        customer.setCustomerStatus("ACTIVE");
        customer.setCreatedAt(now);
        customer.setUpdatedAt(now);

        Customer saved;
        try {
            saved = customerRepository.saveAndFlush(customer);
        } catch (DataIntegrityViolationException exception) {
            // The database can see another registration committed after the email check.
            if (exception.getCause() instanceof ConstraintViolationException violation
                    && CUSTOMER_EMAIL_CONSTRAINT.equals(violation.getConstraintName())) {
                throw new DuplicateCustomerEmailException();
            }
            throw exception;
        }

        return new CustomerRegistrationResponse(saved.getCustomerId(), saved.getFullName(), saved.getEmail(),
                saved.getDateOfBirth(), saved.getPhone(), saved.getCustomerStatus(), saved.getCreatedAt(),
                saved.getUpdatedAt());
    }

    @Override
    public AuthResponse login(LoginRequest request) {
        validatePasswordLength(request.getPassword());

        var credentials = UsernamePasswordAuthenticationToken.unauthenticated(request.getEmail(), request.getPassword());
        var authentication = authenticationManager.authenticate(credentials);
        CustomerPrincipal customer = (CustomerPrincipal) authentication.getPrincipal();
        if (!customer.isActiveCustomer()) {
            throw new BadCredentialsException("Invalid email or password.");
        }
        String accessToken = jwtService.generateAccessToken(customer.getCustomerId(), customer.getUsername());
        return new AuthResponse(accessToken, "Bearer", JwtService.ACCESS_TOKEN_TTL_SECONDS);
    }

    private void validatePasswordLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_PASSWORD_BYTES) {
            throw new BadRequestException("Password must be at most 72 bytes in UTF-8 for BCrypt.");
        }
    }
}
