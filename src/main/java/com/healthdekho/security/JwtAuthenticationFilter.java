package com.healthdekho.security;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthdekho.dto.response.PolicyRegistrationError;
import com.healthdekho.entity.Customer;
import com.healthdekho.repository.CustomerRepository;

import jakarta.persistence.PersistenceException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@RequiredArgsConstructor
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final CustomerRepository customerRepository;
    private final RequestMatcher publicAuthEndpoints;
    private final AuthenticationEntryPoint bearerChallenge;
    private final RequestMatcher policyRegistration;
    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return publicAuthEndpoints.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || (!authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())
                && !"Bearer".equalsIgnoreCase(authorization))) {
            if (policyRegistration.matches(request)) {
                SecurityContextHolder.clearContext();
                reject(request, response);
            } else {
                chain.doFilter(request, response);
            }
            return;
        }

        SecurityContextHolder.clearContext();
        UUID customerId;
        try {
            if (authorization.length() <= BEARER_PREFIX.length()
                    || Collections.list(request.getHeaders(HttpHeaders.AUTHORIZATION)).size() != 1) {
                reject(request, response);
                return;
            }
            String token = authorization.substring(BEARER_PREFIX.length()).strip();
            String subject = jwtService.validateToken(token).getSubject();
            if (subject == null) {
                reject(request, response);
                return;
            }
            customerId = UUID.fromString(subject);
            if (!customerId.toString().equalsIgnoreCase(subject)) {
                reject(request, response);
                return;
            }
        } catch (JwtException | IllegalArgumentException exception) {
            reject(request, response);
            return;
        }

        Customer customer;
        try {
            customer = customerRepository.findById(customerId).orElse(null);
        } catch (DataAccessException | TransactionException | PersistenceException exception) {
            log.error("JWT customer lookup failed (type={})", exception.getClass().getSimpleName());
            if (policyRegistration.matches(request)) {
                writeRegistrationError(response, HttpStatus.INTERNAL_SERVER_ERROR,
                        "Policy registration could not be completed.");
            } else {
                response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
            }
            return;
        }
        if (customer == null || !"ACTIVE".equals(customer.getCustomerStatus())) {
            if (policyRegistration.matches(request)) {
                if (customer == null) {
                    writeRegistrationError(response, HttpStatus.NOT_FOUND, "Customer not found.");
                } else {
                    writeRegistrationError(response, HttpStatus.FORBIDDEN, "Customer account is inactive.");
                }
            } else {
                reject(request, response);
            }
            return;
        }

        var authentication = UsernamePasswordAuthenticationToken.authenticated(customer.getCustomerId(), null, List.of());
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        chain.doFilter(request, response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        if (policyRegistration.matches(request)) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            writeRegistrationError(response, HttpStatus.UNAUTHORIZED, "A valid Bearer token is required.");
            return;
        }
        bearerChallenge.commence(request, response, new BadCredentialsException("Invalid bearer token."));
    }

    private void writeRegistrationError(HttpServletResponse response, HttpStatus status, String message)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), PolicyRegistrationError.of(status, message));
    }
}
