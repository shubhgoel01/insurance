package com.healthdekho;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.healthdekho.entity.Customer;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.security.JwtService;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerLoginTests {

    private static final String PASSWORD = "LogInTest1!";
    private static final String BCRYPT_LIMIT_PASSWORD = "\u00e9".repeat(36);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final String email = UUID.randomUUID() + "@example.com";

    @Test
    void logsInAndIssuesAnHs256TokenForTheRegisteredCustomer() throws Exception {
        String customerId = register(PASSWORD).path("customerId").asText();
        Instant beforeLogin = Instant.now();

        var result = login(email, PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andReturn();

        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(response.propertyStream().map(field -> field.getKey()))
                .containsExactlyInAnyOrder("accessToken", "tokenType", "expiresIn");
        assertThat(result.getRequest().getSession(false)).isNull();

        var token = jwtService.validateToken(response.path("accessToken").asText());
        assertThat(token.getHeaders().get("alg")).isEqualTo("HS256");
        assertThat(token.getSubject()).isEqualTo(customerId);
        assertThat(token.getClaimAsString("email")).isEqualTo(email);
        assertThat(token.getIssuedAt()).isBetween(beforeLogin.minusSeconds(1), Instant.now());
        assertThat(Duration.between(token.getIssuedAt(), token.getExpiresAt())).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void wrongPasswordAndUnknownEmailReturnTheSameAuthenticationError() throws Exception {
        register(PASSWORD);

        JsonNode incorrectPassword = rejectedCredentials(email, "incorrect-password");
        JsonNode unknownEmail = rejectedCredentials(UUID.randomUUID() + "@example.com", PASSWORD);

        assertThat(incorrectPassword).isEqualTo(unknownEmail);
    }

    @ParameterizedTest
    @ValueSource(strings = {"INACTIVE", "active", "ACTIVE "})
    void nonActiveCustomerCannotObtainATokenEvenWithTheCorrectPassword(String customerStatus) throws Exception {
        UUID customerId = UUID.fromString(register(PASSWORD).path("customerId").asText());
        var customer = customerRepository.findById(customerId).orElseThrow();
        customer.setCustomerStatus(customerStatus);
        customerRepository.saveAndFlush(customer);

        JsonNode inactiveCustomer = rejectedCredentials(email, PASSWORD);
        JsonNode unknownEmail = rejectedCredentials(UUID.randomUUID() + "@example.com", PASSWORD);

        assertThat(inactiveCustomer).isEqualTo(unknownEmail);
    }

    @Test
    void acceptsExactly72Utf8PasswordBytes() throws Exception {
        saveLegacyCustomer(BCRYPT_LIMIT_PASSWORD);

        login(email, BCRYPT_LIMIT_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void rejects73Utf8PasswordBytes() throws Exception {
        saveLegacyCustomer(BCRYPT_LIMIT_PASSWORD);

        login(email, BCRYPT_LIMIT_PASSWORD + "x")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Password must be at most 72 bytes in UTF-8 for BCrypt."))
                .andExpect(jsonPath("$.accessToken").doesNotHaveJsonPath());
    }

    @Test
    void legacyCustomerWithNullPhoneCanSignInAndReadTheirProfile() throws Exception {
        String legacyPassword = "old-password";
        saveLegacyCustomer(legacyPassword);
        String body = login(email, legacyPassword).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String accessToken = objectMapper.readTree(body).path("accessToken").asText();

        mvc.perform(get("/api/customers/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.phone").value(nullValue()));
        mvc.perform(get("/api/policies").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void rejectsNonStringPasswords() throws Exception {
        ObjectNode request = objectMapper.createObjectNode().put("email", email).put("password", true);

        postJson("/api/auth/login", request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Customer login validation failed."))
                .andExpect(jsonPath("$.errors.password").value("Expected a JSON string."));
    }

    private JsonNode rejectedCredentials(String address, String password) throws Exception {
        String body = login(address, password)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password."))
                .andExpect(jsonPath("$.accessToken").doesNotHaveJsonPath())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private JsonNode register(String password) throws Exception {
        ObjectNode request = objectMapper.createObjectNode()
                .put("fullName", "Test Customer")
                .put("email", email)
                .put("password", password)
                .put("dateOfBirth", "1995-05-15")
                .put("phone", "9876543210");
        String body = postJson("/api/auth/register", request).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private void saveLegacyCustomer(String password) {
        Instant now = Instant.now();
        var customer = new Customer();
        customer.setFullName("Legacy Customer");
        customer.setEmail(email);
        customer.setDateOfBirth(LocalDate.of(1995, 5, 15));
        customer.setPasswordHash(passwordEncoder.encode(password));
        customer.setCustomerStatus("ACTIVE");
        customer.setCreatedAt(now);
        customer.setUpdatedAt(now);
        customerRepository.saveAndFlush(customer);
    }

    private ResultActions login(String address, String password) throws Exception {
        return postJson("/api/auth/login", objectMapper.createObjectNode().put("email", address)
                .put("password", password));
    }

    private ResultActions postJson(String path, ObjectNode request) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsBytes(request)));
    }
}
