package com.healthdekho.service.recommendation;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.healthdekho.entity.AiRecommendationItem;
import com.healthdekho.entity.AiRecommendationRequest;
import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.security.JwtService;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RecommendationReadApiTests {

    private static final String PATH = "/api/recommendations";
    private static final Instant REQUESTED_AT = Instant.parse("2026-11-27T09:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JwtService jwtService;

    @Value("${JWT_SECRET}")
    private String encodedSigningKey;

    @MockitoBean
    private ChatModel chatModel;

    @AfterEach
    void readsNeverInvokeTheModel() {
        verify(chatModel, never()).call(any(Prompt.class));
        verify(chatModel, never()).stream(any(Prompt.class));
    }

    @Test
    void historyIsEmptyWhenOnlyAnotherCustomerHasRequests() throws Exception {
        var customer = saveCustomer("ACTIVE");
        saveRequest(saveCustomer("ACTIVE"), REQUESTED_AT);
        flushFixtures();

        mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId())))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void historyContainsOnlyOwnedRequestsOrderedByNewestTimestampAndAscendingUuid() throws Exception {
        var customer = saveCustomer("ACTIVE");
        var otherCustomer = saveCustomer("ACTIVE");
        var older = saveRequest(customer, REQUESTED_AT.minusSeconds(60));
        var firstTie = saveRequest(customer, REQUESTED_AT);
        var secondTie = saveRequest(customer, REQUESTED_AT);
        saveRequest(otherCustomer, REQUESTED_AT.plusSeconds(60));
        var expectedIds = Stream.of(firstTie, secondTie).map(this::requestId).map(UUID::toString)
                .sorted().toList();
        flushFixtures();

        mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId()))
                        .header("X-Customer-Id", otherCustomer.getCustomerId().toString())
                        .param("customerId", otherCustomer.getCustomerId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].requestId", contains(
                        expectedIds.get(0), expectedIds.get(1), requestId(older).toString())))
                .andExpect(jsonPath("$[0].requestedAt").value(REQUESTED_AT.toString()))
                .andExpect(jsonPath("$[0].calculatedAge").value(30))
                .andExpect(jsonPath("$[0].recommendations").doesNotExist());
    }

    @Test
    void detailReturnsSavedPreferencesMetadataAndItemsRankedWithCurrentCatalogValues() throws Exception {
        var customer = saveCustomer("ACTIVE");
        var request = saveRequest(customer, REQUESTED_AT);
        request.setInsuranceGoals("Protect household income");
        request.setPreferredTerm(36);
        request.setPreferredType("HEALTH");
        var first = saveProduct("Original policy name");
        var second = saveProduct("Second policy");
        saveItem(request, second, 5, "Reason for the second product", "Suitable alternative");
        saveItem(request, first, 1, "Reason for the first product", "Best fit");
        saveItem(saveRequest(customer, REQUESTED_AT.minusSeconds(60)), first, 1, "Other request", "Other fit");
        entityManager.flush();
        first.setPolicyName("Current policy name");
        first.setPremiumAmount(new BigDecimal("155.50"));
        first.setActive(false);
        flushFixtures();

        mvc.perform(get(PATH + "/{requestId}", requestId(request))
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestId").value(requestId(request).toString()))
                .andExpect(jsonPath("$.insuranceGoals").value("Protect household income"))
                .andExpect(jsonPath("$.preferredTermMonths").value(36))
                .andExpect(jsonPath("$.preferredInsuranceType").value("HEALTH"))
                .andExpect(jsonPath("$.calculatedAge").value(30))
                .andExpect(jsonPath("$.modelName").value("Saved model name"))
                .andExpect(jsonPath("$.modelVersion").value("Saved model version"))
                .andExpect(jsonPath("$.promptVersion").value("v1"))
                .andExpect(jsonPath("$.requestedAt").value(REQUESTED_AT.toString()))
                .andExpect(jsonPath("$.modelId").doesNotExist())
                .andExpect(jsonPath("$.recommendations[*].rankOrder", contains(1, 5)))
                .andExpect(jsonPath("$.recommendations[0].productId").value(first.getProductId().toString()))
                .andExpect(jsonPath("$.recommendations[0].productCode").value(first.getProductCode()))
                .andExpect(jsonPath("$.recommendations[0].policyName").value("Current policy name"))
                .andExpect(jsonPath("$.recommendations[0].policyType").value("HEALTH"))
                .andExpect(jsonPath("$.recommendations[0].termMonths").value(12))
                .andExpect(jsonPath("$.recommendations[0].premiumFrequency").value("MONTHLY"))
                .andExpect(jsonPath("$.recommendations[0].premiumAmount").value(155.5))
                .andExpect(jsonPath("$.recommendations[0].sumInsured").value(10000.0))
                .andExpect(jsonPath("$.recommendations[0].recommendationReason").value("Reason for the first product"))
                .andExpect(jsonPath("$.recommendations[0].suitability").value("Best fit"))
                .andExpect(jsonPath("$.recommendations[1].productId").value(second.getProductId().toString()))
                .andExpect(jsonPath("$.recommendations[1].productCode").value(second.getProductCode()));
    }

    @Test
    void detailIncludesEmptyItemsAndNullablePreferencesForAnOwnedRequest() throws Exception {
        var customer = saveCustomer("ACTIVE");
        var request = saveRequest(customer, REQUESTED_AT);
        flushFixtures();

        mvc.perform(get(PATH + "/{requestId}", requestId(request))
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insuranceGoals").value(nullValue()))
                .andExpect(jsonPath("$.preferredTermMonths").value(nullValue()))
                .andExpect(jsonPath("$.preferredInsuranceType").value(nullValue()))
                .andExpect(jsonPath("$.recommendations").isArray())
                .andExpect(jsonPath("$.recommendations").isEmpty());
    }

    @Test
    void foreignAndUnknownRequestIdsHaveTheSameNotFoundResponse() throws Exception {
        var customer = saveCustomer("ACTIVE");
        var other = saveCustomer("ACTIVE");
        var foreign = saveRequest(other, REQUESTED_AT);
        flushFixtures();

        for (UUID id : List.of(requestId(foreign), UUID.randomUUID())) {
            mvc.perform(get(PATH + "/{requestId}", id)
                            .header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId()))
                            .param("customerId", other.getCustomerId().toString()))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.detail").value("Recommendation request not found."));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/00000000-0000-0000-0000-000000000001"})
    void readsRequireAValidBearerTokenForAnActiveCustomer(String suffix) throws Exception {
        var active = saveCustomer("ACTIVE");
        var inactive = saveCustomer("INACTIVE");
        var deleted = saveCustomer("ACTIVE");
        entityManager.remove(deleted);
        flushFixtures();
        String path = PATH + suffix;

        mvc.perform(get(path)).andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        for (String token : List.of("Bearer invalid-token", expiredBearer(active.getCustomerId()),
                bearer(inactive.getCustomerId()), bearer(deleted.getCustomerId()))) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        }
    }

    @Test
    void anInvalidRequestIdReturnsBadRequest() throws Exception {
        var customer = saveCustomer("ACTIVE");
        flushFixtures();
        mvc.perform(get(PATH + "/invalid").header(HttpHeaders.AUTHORIZATION, bearer(customer.getCustomerId())))
                .andExpect(status().isBadRequest());
    }

    private UUID requestId(AiRecommendationRequest request) {
        return request.getRecommendationRequestId();
    }

    private void flushFixtures() {
        entityManager.flush();
        entityManager.clear();
    }

    private String bearer(UUID customerId) {
        return "Bearer " + jwtService.generateAccessToken(customerId, "informational@example.com");
    }

    private String expiredBearer(UUID customerId) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(Base64.getDecoder().decode(encodedSigningKey)));
        Instant expiration = Instant.now().minusSeconds(120);
        var claims = JwtClaimsSet.builder().subject(customerId.toString())
                .issuedAt(expiration.minusSeconds(900)).expiresAt(expiration).build();
        return "Bearer " + encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private Customer saveCustomer(String status) {
        var customer = new Customer();
        customer.setFullName("Recommendation History Test Customer");
        customer.setEmail(UUID.randomUUID() + "@example.com");
        customer.setPasswordHash("unused-in-test");
        customer.setDateOfBirth(LocalDate.of(1996, 1, 1));
        customer.setCustomerStatus(status);
        customer.setCreatedAt(REQUESTED_AT);
        customer.setUpdatedAt(REQUESTED_AT);
        entityManager.persist(customer);
        return customer;
    }

    private AiRecommendationRequest saveRequest(Customer customer, Instant timestamp) {
        var request = new AiRecommendationRequest();
        request.setCustomer(customer);
        request.setCalculatedAge(30);
        request.setModelName("Saved model name");
        request.setModelVersion("Saved model version");
        request.setPromptVersion("v1");
        request.setRequestedAt(timestamp);
        entityManager.persist(request);
        return request;
    }

    private InsuranceProduct saveProduct(String name) {
        var product = new InsuranceProduct();
        product.setProductCode(UUID.randomUUID().toString());
        product.setPolicyName(name);
        product.setPolicyType("HEALTH");
        product.setTermMonths(12);
        product.setPremiumFrequency("MONTHLY");
        product.setPremiumAmount(new BigDecimal("100.00"));
        product.setSumInsured(new BigDecimal("10000.00"));
        product.setMinEntryAge(18);
        product.setMaxEntryAge(70);
        product.setActive(true);
        entityManager.persist(product);
        return product;
    }

    private void saveItem(AiRecommendationRequest request, InsuranceProduct product, int rank, String reason,
            String suitability) {
        var item = new AiRecommendationItem();
        item.setRecommendationRequest(request);
        item.setProduct(product);
        item.setRankOrder(rank);
        item.setRecommendationReason(reason);
        item.setSuitability(suitability);
        item.setSelectedForRegistration(false);
        entityManager.persist(item);
    }
}
