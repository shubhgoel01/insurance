package com.healthdekho.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.healthdekho.entity.Customer;
import com.healthdekho.repository.CustomerRepository;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class JwtAuthenticationFilterTests {

    private static final String DENIED_ROUTE = "/api/customers/other";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private FilterChainProxy securityChain;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private EntityManager entityManager;

    @Value("${JWT_SECRET}")
    private String encodedSigningKey;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void authenticatesAnActiveCustomerByUuidEvenWhenTheEmailClaimBelongsToSomeoneElse() throws Exception {
        Customer active = saveCustomer("ACTIVE");
        Customer other = saveCustomer("INACTIVE");
        String token = jwtService.generateAccessToken(active.getCustomerId(), other.getEmail());

        // Observe the Authentication at the filter boundary because production still denies this route.
        JwtAuthenticationFilter filter = securityChain.getFilters(DENIED_ROUTE).stream()
                .filter(JwtAuthenticationFilter.class::isInstance)
                .map(JwtAuthenticationFilter.class::cast)
                .findFirst().orElseThrow();
        var request = new MockHttpServletRequest("GET", DENIED_ROUTE);
        request.addHeader(HttpHeaders.AUTHORIZATION, "bEaReR " + token);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (downstreamRequest, downstreamResponse) -> {
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            assertThat(authentication).isNotNull();
            assertThat(authentication.isAuthenticated()).isTrue();
            assertThat(authentication.getPrincipal()).isEqualTo(active.getCustomerId());
            assertThat(authentication.getCredentials()).isNull();
            downstreamResponse.getWriter().write("authenticated");
        });
        assertThat(response.getContentAsString()).isEqualTo("authenticated");
        assertThat(request.getSession(false)).isNull();

        SecurityContextHolder.clearContext();
        bearerRequest(token)
                .andExpect(status().isForbidden())
                .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertUnauthorized(mvc.perform(get(DENIED_ROUTE)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"INACTIVE", "active", "ACTIVE "})
    void rechecksStatusForAnAlreadyIssuedToken(String newStatus) throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        String token = jwtService.generateAccessToken(customer.getCustomerId(), customer.getEmail());

        customer.setCustomerStatus(newStatus);
        customerRepository.saveAndFlush(customer);
        entityManager.clear();

        assertUnauthorized(bearerRequest(token));
    }

    @Test
    void rejectsTokenAfterTheCustomerIsDeleted() throws Exception {
        Customer customer = saveCustomer("ACTIVE");
        String token = jwtService.generateAccessToken(customer.getCustomerId(), customer.getEmail());

        customerRepository.delete(customer);
        customerRepository.flush();
        entityManager.clear();

        assertUnauthorized(bearerRequest(token));
    }

    @Test
    void rejectsAnExpiredTokenForAnActiveCustomer() throws Exception {
        Customer active = saveCustomer("ACTIVE");
        String expired = sign(active.getCustomerId().toString(), Instant.now().minusSeconds(1));

        assertUnauthorized(bearerRequest(expired));
    }

    @Test
    void rejectsAnInvalidSignatureForAnActiveCustomer() throws Exception {
        Customer active = saveCustomer("ACTIVE");
        byte[] otherKey = new byte[32];
        new SecureRandom().nextBytes(otherKey);
        var otherSigner = new JwtService(Base64.getEncoder().encodeToString(otherKey));
        String token = otherSigner.generateAccessToken(active.getCustomerId(), active.getEmail());

        assertUnauthorized(bearerRequest(token));
    }

    @Test
    void rejectsASignedTokenWithAMalformedUuidSubject() throws Exception {
        String token = sign("1-2-3-4-5", Instant.now().plusSeconds(60));

        assertUnauthorized(bearerRequest(token));
    }

    @Test
    void rejectsAMalformedToken() throws Exception {
        assertUnauthorized(bearerRequest("not-a-jwt"));
    }

    @Test
    void missingTokenOnGetAndPostIsRejectedWithoutCreatingASession() throws Exception {
        assertUnauthorized(mvc.perform(get(DENIED_ROUTE)));
        assertUnauthorized(mvc.perform(post(DENIED_ROUTE)));
    }

    @Test
    void ignoresAnExistingAuthenticatedHttpSession() throws Exception {
        Customer active = saveCustomer("ACTIVE");
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(active.getCustomerId(), null, List.of()));
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);

        mvc.perform(get(DENIED_ROUTE).session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(result -> assertThat(result.getRequest().getSession(false)).isSameAs(session));
    }

    @Test
    void rejectsHttpBasicEvenWithValidCustomerCredentials() throws Exception {
        Customer active = saveCustomer("ACTIVE");

        assertUnauthorized(mvc.perform(get(DENIED_ROUTE).with(httpBasic(active.getEmail(), "test-password"))));
    }

    @Test
    void registrationAndLoginRemainPublicWithAStaleAuthorizationHeader() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        mvc.perform(post("/api/auth/register").header(HttpHeaders.AUTHORIZATION, "Bearer stale")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Test Customer","email":"%s","password":"JwtTest1!",
                                 "dateOfBirth":"1995-05-15","phone":"9876543210"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());

        mvc.perform(post("/api/auth/login").header(HttpHeaders.AUTHORIZATION, "Bearer stale")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"JwtTest1!"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
    }

    private ResultActions bearerRequest(String token) throws Exception {
        return mvc.perform(get(DENIED_ROUTE).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private void assertUnauthorized(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andExpect(content().string(""))
                .andExpect(mvcResult -> assertThat(mvcResult.getRequest().getSession(false)).isNull());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    private Customer saveCustomer(String status) {
        Customer customer = new Customer();
        customer.setEmail(UUID.randomUUID() + "@example.com");
        customer.setFullName("Test Customer");
        customer.setPasswordHash(passwordEncoder.encode("test-password"));
        customer.setDateOfBirth(LocalDate.of(1995, 5, 15));
        customer.setCustomerStatus(status);
        customer.setCreatedAt(Instant.now());
        customer.setUpdatedAt(customer.getCreatedAt());
        Customer saved = customerRepository.saveAndFlush(customer);
        entityManager.clear();
        return saved;
    }

    private String sign(String subject, Instant expiration) throws JOSEException {
        var claims = new JWTClaimsSet.Builder().subject(subject).expirationTime(Date.from(expiration)).build();
        var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        token.sign(new MACSigner(Base64.getDecoder().decode(encodedSigningKey)));
        return token.serialize();
    }
}
