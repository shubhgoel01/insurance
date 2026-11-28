package com.healthdekho.service.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthdekho.config.BedrockModelMetadataProperties;
import com.healthdekho.dto.request.RecommendationInputRequest;
import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.repository.InsuranceProductRepository;
import com.healthdekho.security.JwtService;
import com.healthdekho.service.recommendation.RecommendationGenerationResult.Recommendation;
import com.healthdekho.service.recommendation.RecommendationPreparation.Product;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

@SpringBootTest(properties = {
        "BEDROCK_CONVERSE_MODEL=" + RecommendationApiTests.MODEL_ID,
        "BEDROCK_MODEL_NAME=API fixture model",
        "BEDROCK_MODEL_VERSION=API fixture version"})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class RecommendationApiTests {

    static final String MODEL_ID = "api-fixture-profile";
    private static final String PATH = "/api/recommendations";
    private static final LocalDate PROFILE_DOB = LocalDate.of(2000, 1, 1);
    private static final RecommendationInputRequest EMPTY_REQUEST = new RecommendationInputRequest(null, null, null, null);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private InsuranceProductRepository productRepository;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Value("${JWT_SECRET}")
    private String encodedSigningKey;

    @MockitoBean
    private ChatModel chatModel;
    @MockitoSpyBean
    private RecommendationInputService inputService;
    @MockitoSpyBean
    private RecommendationGenerationService generationService;
    @MockitoSpyBean
    private BedrockModelMetadataProperties metadata;

    private final List<UUID> customerIds = new ArrayList<>();
    private final List<UUID> productIds = new ArrayList<>();
    private Customer customer;

    @BeforeEach
    void createCustomer() {
        customer = saveCustomer("ACTIVE");
    }

    @AfterEach
    void cleanUpFixtures() {
        transactionTemplate.executeWithoutResult(transaction -> {
            for (UUID id : customerIds) {
                jdbc.update("""
                        delete from ai_recommendation_item where recommendation_request_id in
                            (select recommendation_request_id from ai_recommendation_request where customer_id = ?)
                        """, id);
                jdbc.update("delete from ai_recommendation_request where customer_id = ?", id);
                jdbc.update("""
                        delete from premium_installment where policy_id in
                            (select policy_id from customer_policy where customer_id = ?)
                        """, id);
                jdbc.update("delete from customer_policy where customer_id = ?", id);
                jdbc.update("delete from customer where customer_id = ?", id);
            }
            productIds.forEach(id -> jdbc.update("delete from insurance_product where product_id = ?", id));
        });
    }

    @Test
    void returnsRankedCatalogFieldsAndPersistsTheSuppliedInputsForTheJwtCustomer() throws Exception {
        var first = saveProduct("First policy", "HEALTH", 24, "MONTHLY", "975.15", "125000.00");
        var second = saveProduct("Second policy", "LIFE", 36, "YEARLY", "3210.00", "987654.25");
        var other = saveCustomer("ACTIVE");
        configureModel();
        when(chatModel.call(any(Prompt.class))).thenReturn(modelResponse(item(first.productId(), 4),
                item(second.productId(), 1)));
        LocalDate suppliedDob = LocalDate.of(1995, 3, 17);
        int age = Period.between(suppliedDob, LocalDate.now()).getYears();
        var response = mvc.perform(post(PATH).header(HttpHeaders.AUTHORIZATION, bearer(customer))
                        .header("X-Customer-Id", other.getCustomerId().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"dateOfBirth":"1995-03-17","insuranceGoals":"Family coverage",
                                 "preferredTerm":36,"preferredType":"LIFE","customerId":"%s"}
                                """.formatted(other.getCustomerId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.calculatedAge").value(age))
                .andExpect(jsonPath("$.recommendations.length()").value(2))
                .andExpect(jsonPath("$.recommendations[0].productId").value(second.productId().toString()))
                .andExpect(jsonPath("$.recommendations[0].productCode").value(second.productCode()))
                .andExpect(jsonPath("$.recommendations[0].policyName").value("Second policy"))
                .andExpect(jsonPath("$.recommendations[0].policyType").value("LIFE"))
                .andExpect(jsonPath("$.recommendations[0].termMonths").value(36))
                .andExpect(jsonPath("$.recommendations[0].premiumFrequency").value("YEARLY"))
                .andExpect(jsonPath("$.recommendations[0].premiumAmount").value(3210.0))
                .andExpect(jsonPath("$.recommendations[0].sumInsured").value(987654.25))
                .andExpect(jsonPath("$.recommendations[0].recommendationReason").value("Model reason"))
                .andExpect(jsonPath("$.recommendations[0].suitability").value("Model fit"))
                .andExpect(jsonPath("$.recommendations[0].rankOrder").value(1))
                .andExpect(jsonPath("$.recommendations[1].productId").value(first.productId().toString()))
                .andExpect(jsonPath("$.recommendations[1].productCode").value(first.productCode()))
                .andExpect(jsonPath("$.recommendations[1].rankOrder").value(4))
                .andExpect(jsonPath("$.customerId").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        UUID requestId = UUID.fromString(objectMapper.readTree(response).path("requestId").textValue());
        var saved = jdbc.queryForMap("select * from ai_recommendation_request where recommendation_request_id = ?",
                requestId);
        assertThat(saved).containsEntry("customer_id", customer.getCustomerId())
                .containsEntry("insurance_goals", "Family coverage").containsEntry("preferred_term", 36)
                .containsEntry("preferred_type", "LIFE").containsEntry("calculated_age", age);
        assertThat(requestCount(other.getCustomerId())).isZero();
        assertThat(jdbc.queryForList("select product_id from ai_recommendation_item "
                + "where recommendation_request_id = ? order by rank_order", UUID.class, requestId))
                .containsExactly(second.productId(), first.productId());
    }

    @Test
    void registersTheSelectedRecommendationUsingItsReturnedProductIdAndAStartDate() throws Exception {
        var product = saveProduct("Recommended cover", "HEALTH", 12, "MONTHLY", "100.00", "1000.00");
        configureModel();
        when(chatModel.call(any(Prompt.class))).thenReturn(modelResponse(item(product.productId(), 1)));
        String authorization = bearer(customer);
        var recommendation = submit(authorization, "{}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID selectedId = UUID.fromString(objectMapper.readTree(recommendation).path("recommendations")
                .path(0).path("productId").textValue());
        LocalDate startDate = LocalDate.now().plusDays(1);

        mvc.perform(post("/api/policies").header(HttpHeaders.AUTHORIZATION, authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"%s","startDate":"%s"}
                                """.formatted(selectedId, startDate)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.policyName").value("Recommended cover"))
                .andExpect(jsonPath("$.startDate").value(startDate.toString()));

        assertThat(selectedId).isEqualTo(product.productId());
        assertThat(jdbc.queryForObject("select product_id from customer_policy where customer_id = ?",
                UUID.class, customer.getCustomerId())).isEqualTo(product.productId());
    }

    @Test
    void acceptsTheStageOneFieldNamesAndUsesTheProfileDobWhenOmitted() throws Exception {
        var product = saveProduct("Test cover", "HEALTH", 12, "MONTHLY", "100.00", "1000.00");
        configureModel();
        when(chatModel.call(any(Prompt.class))).thenReturn(modelResponse(item(product.productId(), 1)));

        submit(bearer(customer), """
                {"preferredTermMonths":12,"preferredInsuranceType":"HEALTH"}
                """).andExpect(status().isCreated())
                .andExpect(jsonPath("$.calculatedAge").value(Period.between(PROFILE_DOB, LocalDate.now()).getYears()))
                .andExpect(jsonPath("$.recommendations[0].productCode").value(product.productCode()));
        assertThat(jdbc.queryForMap("select insurance_goals, preferred_term, preferred_type "
                + "from ai_recommendation_request where customer_id = ?", customer.getCustomerId()))
                .containsEntry("insurance_goals", null).containsEntry("preferred_term", 12)
                .containsEntry("preferred_type", "HEALTH");
    }

    @Test
    void returnsACreatedRequestWithNoItemsWhenTheEligibleCatalogIsEmpty() throws Exception {
        doReturn(preparation(List.of())).when(inputService).prepare(EMPTY_REQUEST);
        configureModel();

        var response = submit(bearer(customer), "{}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.recommendations").isEmpty()).andReturn().getResponse().getContentAsString();
        UUID requestId = UUID.fromString(objectMapper.readTree(response).path("requestId").textValue());
        assertThat(requestCount(customer.getCustomerId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from ai_recommendation_item where recommendation_request_id = ?",
                Integer.class, requestId)).isZero();
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"preferredTerm\":0}", "{\"preferredTerm\":12.5}", "{\"preferredType\":true}",
            "{\"insuranceGoals\":10}", "{\"dateOfBirth\":\"invalid\"}", "{\"dateOfBirth\":123}",
            "{\"dateOfBirth\":\"2999-01-01\"}", "{"})
    void rejectsInvalidInputsWithoutGeneratingOrSaving(String body) throws Exception {
        submit(bearer(customer), body).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        verify(chatModel, never()).call(any(Prompt.class));
        assertThat(requestCount(customer.getCustomerId())).isZero();
    }

    @Test
    void requiresAValidJwtForAnActiveCustomer() throws Exception {
        var inactive = saveCustomer("INACTIVE");
        var deleted = saveCustomer("ACTIVE");
        String deletedToken = bearer(deleted);
        customerRepository.deleteById(deleted.getCustomerId());
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized()).andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        for (String authorization : List.of("Bearer invalid-token", expiredBearer(customer), bearer(inactive),
                deletedToken)) {
            submit(authorization, "{}").andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        }
        mvc.perform(delete(PATH).header(HttpHeaders.AUTHORIZATION, bearer(customer))).andExpect(status().isForbidden());
        verify(chatModel, never()).call(any(Prompt.class));
        assertThat(requestCount(customer.getCustomerId())).isZero();
        assertThat(requestCount(inactive.getCustomerId())).isZero();
    }

    @Test
    void returnsABadGatewayAndDoesNotSaveWhenBedrockFails() throws Exception {
        saveProduct("Test cover", "HEALTH", 12, "MONTHLY", "100.00", "1000.00");
        configureModel();
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("raw provider diagnostic"));

        submit(bearer(customer), "{}").andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("The recommendation provider could not complete the request."))
                .andExpect(jsonPath("$.cause").doesNotExist())
                .andExpect(jsonPath("$.causeType").doesNotExist())
                .andExpect(content().string(not(containsString("raw provider diagnostic"))));
        assertThat(requestCount(customer.getCustomerId())).isZero();
    }

    @Test
    void returnsABadGatewayAndDoesNotSaveOrLogInvalidModelOutput(CapturedOutput output) throws Exception {
        saveProduct("Test cover", "HEALTH", 12, "MONTHLY", "100.00", "1000.00");
        configureModel();
        when(chatModel.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(new AssistantMessage("raw malformed output")))));

        submit(bearer(customer), "{}").andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("The recommendation provider returned an invalid response."))
                .andExpect(jsonPath("$.validationFailure").doesNotExist())
                .andExpect(jsonPath("$.finishReason").doesNotExist())
                .andExpect(jsonPath("$.outputTokens").doesNotExist())
                .andExpect(content().string(not(containsString("raw malformed output"))));
        assertThat(requestCount(customer.getCustomerId())).isZero();
        assertThat(output.getAll()).contains("reason=INVALID_RESPONSE")
                .doesNotContain("raw malformed output", "Could not parse the given text");
    }

    @Test
    void rejectsAModelInventedProductIdWithoutReturningOrSavingIt() throws Exception {
        saveProduct("Test cover", "HEALTH", 12, "MONTHLY", "100.00", "1000.00");
        configureModel();
        UUID inventedId = UUID.randomUUID();
        when(chatModel.call(any(Prompt.class))).thenReturn(modelResponse(item(inventedId, 1)));

        submit(bearer(customer), "{}").andExpect(status().isBadGateway())
                .andExpect(content().string(not(containsString(inventedId.toString()))));
        assertThat(requestCount(customer.getCustomerId())).isZero();
    }

    @Test
    void returnsServiceUnavailableWithoutGeneratingWhenMetadataIsMissing() throws Exception {
        doAnswer(invocation -> new BedrockModelMetadataProperties(MODEL_ID, "", "Fixture version")
                .requireForPersistence()).when(metadata).requireForPersistence();

        submit(bearer(customer), "{}").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("The recommendation service is unavailable because model configuration is incomplete."))
                .andExpect(content().string(not(containsString("BEDROCK_MODEL_NAME"))));
        verify(chatModel, never()).call(any(Prompt.class));
        assertThat(requestCount(customer.getCustomerId())).isZero();
    }

    @Test
    void returnsASanitizedServerErrorWhenTheWriteRollsBack() throws Exception {
        var product = saveProduct("Test cover", "HEALTH", 12, "MONTHLY", "100.00", "1000.00");
        // Exercise the database write failure independently of Stage 3's duplicate validation.
        doReturn(new RecommendationGenerationResult(preparation(List.of(product)), "v1", MODEL_ID,
                List.of(new Recommendation(product, 1, "Reason 1", "Fit 1"),
                        new Recommendation(product, 2, "Reason 2", "Fit 2"))))
                .when(generationService).generate(EMPTY_REQUEST);

        submit(bearer(customer), "{}").andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("The recommendation request could not be completed."))
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(content().string(not(containsString("uq_ai_recommendation_item_request_product"))));
        assertThat(requestCount(customer.getCustomerId())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from ai_recommendation_item where product_id = ?",
                Integer.class, product.productId())).isZero();
    }

    private ResultActions submit(String authorization, String body) throws Exception {
        return mvc.perform(post(PATH).header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void configureModel() {
        when(chatModel.getDefaultOptions()).thenReturn(ChatOptions.builder().model(MODEL_ID).build());
    }

    private static ChatResponse modelResponse(String... items) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(
                "{\"recommendations\":[" + String.join(",", items) + "]}"))));
    }

    private static String item(UUID productId, int rank) {
        return """
                {"productId":"%s","rankOrder":%d,"recommendationReason":"Model reason","suitability":"Model fit"}"""
                .formatted(productId, rank);
    }

    private String bearer(Customer owner) {
        return "Bearer " + jwtService.generateAccessToken(owner.getCustomerId(), "informational@example.com");
    }

    private String expiredBearer(Customer owner) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(Base64.getDecoder().decode(encodedSigningKey)));
        Instant expiresAt = Instant.now().minusSeconds(120);
        var claims = JwtClaimsSet.builder().subject(owner.getCustomerId().toString()).issuedAt(expiresAt.minusSeconds(900))
                .expiresAt(expiresAt).build();
        return "Bearer " + encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private int requestCount(UUID customerId) {
        return jdbc.queryForObject("select count(*) from ai_recommendation_request where customer_id = ?",
                Integer.class, customerId);
    }

    private RecommendationPreparation preparation(List<Product> products) {
        return new RecommendationPreparation(customer.getCustomerId(), 26, null, null, null, products);
    }

    private Customer saveCustomer(String status) {
        var newCustomer = new Customer();
        newCustomer.setFullName("Recommendation API Test Customer");
        newCustomer.setEmail(UUID.randomUUID() + "@example.com");
        newCustomer.setPasswordHash("unused-in-test");
        newCustomer.setDateOfBirth(PROFILE_DOB);
        newCustomer.setCustomerStatus(status);
        newCustomer.setCreatedAt(Instant.now());
        newCustomer.setUpdatedAt(newCustomer.getCreatedAt());
        var saved = customerRepository.saveAndFlush(newCustomer);
        customerIds.add(saved.getCustomerId());
        return saved;
    }

    private Product saveProduct(String name, String type, int term, String frequency, String premium, String sumInsured) {
        var product = new InsuranceProduct();
        product.setProductCode(UUID.randomUUID().toString());
        product.setPolicyName(name);
        product.setPolicyType(type);
        product.setTermMonths(term);
        product.setPremiumFrequency(frequency);
        product.setPremiumAmount(new BigDecimal(premium));
        product.setSumInsured(new BigDecimal(sumInsured));
        product.setMinEntryAge(18);
        product.setMaxEntryAge(70);
        product.setActive(true);
        var saved = productRepository.saveAndFlush(product);
        productIds.add(saved.getProductId());
        return new Product(saved.getProductId(), saved.getProductCode(), saved.getPolicyName(), saved.getPolicyType(),
                saved.getTermMonths(), saved.getSumInsured(), saved.getPremiumFrequency(), saved.getPremiumAmount());
    }
}
