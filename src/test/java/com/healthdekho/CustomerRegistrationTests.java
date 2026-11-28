package com.healthdekho;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.healthdekho.repository.CustomerRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class CustomerRegistrationTests {

    private static final String PASSWORD = "Register1!";
    private static final String PHONE = "+919876543210";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoSpyBean
    private PasswordEncoder passwordEncoder;

    @MockitoSpyBean
    private CustomerRepository customerRepository;

    private final String email = UUID.randomUUID() + "@example.com";

    @Test
    void registersCustomerAndPersistsOnlyTheBcryptHash() throws Exception {
        Instant beforeRegistration = Instant.now();

        String body = register(validRequest())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fullName").value("Asha Kumar"))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.dateOfBirth").value("1995-05-15"))
                .andExpect(jsonPath("$.phone").value(PHONE))
                .andExpect(jsonPath("$.customerStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.password").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.passwordHash").doesNotHaveJsonPath())
                .andExpect(content().string(not(containsString(PASSWORD))))
                .andReturn().getResponse().getContentAsString();

        var response = objectMapper.readTree(body);
        UUID customerId = UUID.fromString(response.path("customerId").asText());
        Instant createdAt = Instant.parse(response.path("createdAt").asText());
        Instant updatedAt = Instant.parse(response.path("updatedAt").asText());
        assertThat(createdAt).isBetween(beforeRegistration, Instant.now());
        assertThat(updatedAt).isEqualTo(createdAt);

        jdbc.queryForObject("""
                SELECT full_name, email, password_hash, date_of_birth, phone, status, created_at, updated_at
                FROM customer WHERE customer_id = ?
                """, (row, rowNumber) -> {
            String hash = row.getString("password_hash");
            assertThat(hash).startsWith("$2a$").isNotEqualTo(PASSWORD);
            assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
            assertThat(body).doesNotContain(hash);
            assertThat(row.getString("full_name")).isEqualTo("Asha Kumar");
            assertThat(row.getString("email")).isEqualTo(email);
            assertThat(row.getObject("date_of_birth", LocalDate.class)).isEqualTo(LocalDate.of(1995, 5, 15));
            assertThat(row.getString("phone")).isEqualTo(PHONE);
            assertThat(row.getString("status")).isEqualTo("ACTIVE");
            assertThat(row.getTimestamp("created_at")).isEqualTo(row.getTimestamp("updated_at"));
            return customerId;
        }, customerId);
    }

    @Test
    void rejectsDuplicateEmail() throws Exception {
        register(validRequest()).andExpect(status().isCreated());

        register(validRequest())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A customer with this email is already registered."));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM customer WHERE email = ?", Long.class, email))
                .isEqualTo(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentRegistrationsCommitOnlyOneCustomer(CapturedOutput output) throws Exception {
        CyclicBarrier bothPassedEmailCheck = new CyclicBarrier(2);
        doAnswer(invocation -> {
            bothPassedEmailCheck.await(10, TimeUnit.SECONDS);
            return invocation.callRealMethod();
        }).when(passwordEncoder).encode(PASSWORD);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> register(validRequest()).andReturn().getResponse());
            var second = executor.submit(() -> register(validRequest()).andReturn().getResponse());
            var firstResponse = first.get(20, TimeUnit.SECONDS);
            var secondResponse = second.get(20, TimeUnit.SECONDS);

            assertThat(new int[]{firstResponse.getStatus(), secondResponse.getStatus()})
                    .containsExactlyInAnyOrder(201, 409);
            var loser = firstResponse.getStatus() == 409 ? firstResponse : secondResponse;
            assertThat(objectMapper.readTree(loser.getContentAsString()).path("detail").asText())
                    .isEqualTo("A customer with this email is already registered.");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM customer WHERE email = ?", Long.class, email))
                    .isEqualTo(1);
            assertThat(output.getAll()).doesNotContain(email, "customer_email_key");
        } finally {
            jdbc.update("DELETE FROM customer WHERE email = ?", email);
        }
    }

    @Test
    void unexpectedDatabaseFailureUsesSafeResponseAndDiagnostics(CapturedOutput output) throws Exception {
        String simulatedRowDetail = "Failing row contains (private-customer, private-hash).";
        doThrow(new DataIntegrityViolationException(simulatedRowDetail,
                new SQLException(simulatedRowDetail, "23514")))
                .when(customerRepository).saveAndFlush(any());

        register(validRequest())
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Customer registration could not be completed."))
                .andExpect(content().string(not(containsString(simulatedRowDetail))));

        assertThat(output.getAll())
                .contains("Customer registration database failure (type=DataIntegrityViolationException, SQLSTATE=23514)")
                .doesNotContain("private-customer", "private-hash", email, PASSWORD);
    }

    @ParameterizedTest
    @ValueSource(strings = {"invalid-email", "test@gmail", "test@gmail.c", "test@gmail.1n",
            "test@gmail.", "test@-gmail.com", "test..name@gmail.com"})
    void rejectsInvalidEmail(String address) throws Exception {
        register(validRequest().put("email", address))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").value(containsString("valid email address")));

        verify(customerRepository, never()).existsByEmail(anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"gmail.com", "gmail.in", "gmail.co.in", "example.org", "example.travel", "example.xn--p1ai"})
    void acceptsValidEmailSuffixes(String domain) throws Exception {
        String address = UUID.randomUUID() + ".test@" + domain;
        register(validRequest().put("email", address))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(address));
    }

    @ParameterizedTest
    @ValueSource(strings = {"9876543210", "+919876543210"})
    void acceptsIndianMobileNumbers(String phone) throws Exception {
        register(validRequest().put("phone", phone))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phone").value(phone));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "987654321", "98765432101", "987654321a",
            "+929876543210", "+91 9876543210", "1234567890"})
    void rejectsInvalidMobileNumbers(String phone) throws Exception {
        register(validRequest().put("phone", phone))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.phone").value(containsString("10-digit Indian mobile number")));
    }

    @Test
    void rejectsNullPhone() throws Exception {
        register(validRequest().putNull("phone"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.phone").value("Phone number is required."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"fullName", "email", "password", "dateOfBirth", "phone"})
    void rejectsMissingRequiredField(String field) throws Exception {
        ObjectNode request = validRequest();
        request.remove(field);

        register(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors." + field).exists());
    }

    @Test
    void rejectsFutureDateOfBirth() throws Exception {
        register(validRequest().put("dateOfBirth", LocalDate.now().plusDays(1).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.dateOfBirth").value("Date of birth cannot be in the future."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"fullName", "phone"})
    void rejectsNulBeforeAccessingTheDatabase(String field) throws Exception {
        register(validRequest().put(field, "value" + (char) 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors." + field).value(containsString(
                        "phone".equals(field) ? "10-digit Indian mobile number" : "must not contain NUL characters")));

        verify(customerRepository, never()).existsByEmail(anyString());
        verify(customerRepository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"fullName", "email", "password", "phone"})
    void rejectsNumericAndBooleanValuesForStringFields(String field) throws Exception {
        register(validRequest().put(field, 1234))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors." + field).value("Expected a JSON string."));
        register(validRequest().put(field, true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors." + field).value("Expected a JSON string."));
    }

    @Test
    void malformedJsonUsesAGenericError() throws Exception {
        mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Provide a valid JSON request body."));
    }

    @Test
    void invalidDateFormatUsesADateFieldError() throws Exception {
        register(validRequest().put("dateOfBirth", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.dateOfBirth").value("Provide a valid date in YYYY-MM-DD format."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Abcdef1!", "Abcdefghijklmn1!"})
    void acceptsAllFivePasswordRequirementsAndHashesTheExactPassword(String password) throws Exception {
        register(validRequest().put("password", password)).andExpect(status().isCreated());

        String hash = jdbc.queryForObject("SELECT password_hash FROM customer WHERE email = ?", String.class, email);
        assertThat(passwordEncoder.matches(password, hash)).isTrue();
    }

    @Test
    void countsUnicodeCodePointsRatherThanUtf16Units() throws Exception {
        String mixedUnicode = "\u00c9a\u0663";
        String symbol = "\uD83E\uDD1D";
        register(validRequest().put("password", mixedUnicode + symbol.repeat(4)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());
        register(validRequest().put("password", mixedUnicode + symbol.repeat(13)))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Abc1!aa", "Abcdefghijklmno1!", "abcdef1!", "ABCDEF1!", "Abcdefg!", "Abcdef12",
            "Abcdef1 ", "   ", ""})
    void rejectsEachUnmetPasswordRequirementBeforeHashingOrDatabaseAccess(String password, CapturedOutput output)
            throws Exception {
        register(validRequest().put("password", password))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").value(containsString("Use 8 to 16 characters")));

        verify(passwordEncoder, never()).encode(anyString());
        verify(customerRepository, never()).existsByEmail(anyString());
        if (!password.isBlank()) {
            assertThat(output.getAll()).doesNotContain(password);
        }
    }

    private ObjectNode validRequest() {
        return objectMapper.createObjectNode()
                .put("fullName", "Asha Kumar")
                .put("email", email)
                .put("password", PASSWORD)
                .put("dateOfBirth", "1995-05-15")
                .put("phone", PHONE);
    }

    private ResultActions register(ObjectNode request) throws Exception {
        return mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsBytes(request)));
    }
}
