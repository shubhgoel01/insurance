package com.healthdekho.service.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.healthdekho.config.BedrockModelMetadataProperties;
import com.healthdekho.dto.request.RecommendationInputRequest;
import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.repository.AiRecommendationItemRepository;
import com.healthdekho.repository.AiRecommendationRequestRepository;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.repository.InsuranceProductRepository;
import com.healthdekho.service.recommendation.RecommendationGenerationResult.Recommendation;
import com.healthdekho.service.recommendation.RecommendationPreparation.Product;

@SpringBootTest(properties = {
        "BEDROCK_CONVERSE_MODEL=" + RecommendationPersistenceIntegrationTests.MODEL_ID,
        "BEDROCK_MODEL_NAME=Fixture model",
        "BEDROCK_MODEL_VERSION=Fixture version"})
class RecommendationPersistenceIntegrationTests {

    static final String MODEL_ID = "fixture-profile";
    private static final LocalDate PROFILE_DOB = LocalDate.of(2000, 1, 1);
    private static final RecommendationInputRequest EMPTY_INPUT = new RecommendationInputRequest(null, null, null, null);

    @Autowired
    private RecommendationPersistenceService persistenceService;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private InsuranceProductRepository productRepository;

    @Autowired
    private AiRecommendationRequestRepository requestRepository;

    @Autowired
    private AiRecommendationItemRepository itemRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private ChatModel chatModel;

    @MockitoSpyBean
    private RecommendationGenerationService generationService;

    @MockitoSpyBean
    private RecommendationInputService inputService;

    private UUID customerId;
    private final List<UUID> fixtureProductIds = new ArrayList<>();

    @BeforeEach
    void saveAuthenticatedCustomer() {
        var customer = new Customer();
        customer.setFullName("Persistence Fixture Customer");
        customer.setEmail(UUID.randomUUID() + "@example.com");
        customer.setPasswordHash("unused-in-test");
        customer.setDateOfBirth(PROFILE_DOB);
        customer.setCustomerStatus("ACTIVE");
        customer.setCreatedAt(Instant.now());
        customer.setUpdatedAt(customer.getCreatedAt());
        customerId = customerRepository.saveAndFlush(customer).getCustomerId();

        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(customerId, null, List.of()));
        SecurityContextHolder.setContext(context);
    }

    @AfterEach
    void cleanUpFixtures() {
        SecurityContextHolder.clearContext();
        transactionTemplate.executeWithoutResult(transaction -> {
            jdbc.update("""
                    delete from ai_recommendation_item
                    where recommendation_request_id in (
                        select recommendation_request_id from ai_recommendation_request where customer_id = ?
                    )
                    """, customerId);
            jdbc.update("delete from ai_recommendation_request where customer_id = ?", customerId);
            jdbc.update("delete from customer where customer_id = ?", customerId);
            fixtureProductIds.forEach(id -> jdbc.update("delete from insurance_product where product_id = ?", id));
        });
    }

    @Test
    void persistsASingleRecommendationWithTheAuthenticatedCustomerAndConfiguredMetadata() {
        var product = saveProduct(true);
        configureModel();
        mockRecommendations(modelItem(product.productId(), 2, "Fits the budget", "Appropriate cover"));
        var input = new RecommendationInputRequest(null, "Family protection", 24, "HEALTH");
        Instant before = Instant.now();

        var result = persistenceService.generateAndPersist(input);

        var request = jdbc.queryForMap("select * from ai_recommendation_request where recommendation_request_id = ?",
                result.requestId());
        assertThat(request)
                .containsEntry("customer_id", customerId)
                .containsEntry("insurance_goals", "Family protection")
                .containsEntry("preferred_term", 24)
                .containsEntry("preferred_type", "HEALTH")
                .containsEntry("calculated_age", Period.between(PROFILE_DOB, LocalDate.now()).getYears())
                .containsEntry("model_name", "Fixture model")
                .containsEntry("model_version", "Fixture version")
                .containsEntry("prompt_version", "v1");
        assertThat(((Timestamp) request.get("requested_at")).toInstant())
                .isBetween(before.truncatedTo(ChronoUnit.MICROS), Instant.now().plus(1, ChronoUnit.MICROS));
        assertThat(items(result.requestId())).singleElement().satisfies(item -> assertThat(item)
                .containsEntry("recommendation_request_id", result.requestId())
                .containsEntry("product_id", product.productId())
                .containsEntry("rank_order", 2)
                .containsEntry("recommendation_reason", "Fits the budget")
                .containsEntry("suitability", "Appropriate cover")
                .containsEntry("selected_for_registration", false));
        assertThat(ownedRequestCount()).isEqualTo(1);
    }

    @Test
    void persistsExactlyTheValidatedProductIdsAndRanksForOneRequest() {
        var first = saveProduct(true);
        var second = saveProduct(true);
        saveProduct(true);
        configureModel();
        mockRecommendations(modelItem(first.productId(), 4, "First reason", "First fit"),
                modelItem(second.productId(), 1, "Second reason", "Second fit"));

        var result = persistenceService.generateAndPersist(EMPTY_INPUT);

        var rows = items(result.requestId());
        assertThat(rows).extracting(item -> item.get("product_id"))
                .containsExactly(second.productId(), first.productId());
        assertThat(rows).extracting(item -> item.get("rank_order")).containsExactly(1, 4);
        assertThat(rows).allSatisfy(item -> assertThat(item).containsEntry("selected_for_registration", false));
        assertThat(result.generation().recommendations()).extracting(Recommendation::product)
                .containsExactly(second, first);
        assertThat(ownedRequestCount()).isEqualTo(1);
    }

    @Test
    void persistsAnEmptyCatalogAsARequestWithNoItemsAndSkipsBedrock() {
        doReturn(preparation(List.of())).when(inputService).prepare(EMPTY_INPUT);
        configureModel();

        var result = persistenceService.generateAndPersist(EMPTY_INPUT);

        assertThat(result.generation().recommendations()).isEmpty();
        assertThat(items(result.requestId())).isEmpty();
        assertThat(ownedRequestCount()).isEqualTo(1);
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void missingMetadataPreventsGenerationAndPersistence() {
        var service = new RecommendationPersistenceService(generationService,
                new BedrockModelMetadataProperties(MODEL_ID, "", "Fixture version"),
                customerRepository, productRepository, requestRepository, itemRepository, transactionTemplate);

        assertThatThrownBy(() -> service.generateAndPersist(EMPTY_INPUT)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BEDROCK_MODEL_NAME");
        verify(generationService, never()).generate(any());
        verify(chatModel, never()).call(any(Prompt.class));
        assertThat(ownedRequestCount()).isZero();
    }

    @Test
    void rejectsMetadataThatDoesNotDescribeTheInvocation() {
        doReturn(new RecommendationGenerationResult(preparation(List.of()), "v1", "another-profile", null, List.of()))
                .when(generationService).generate(EMPTY_INPUT);

        assertThatThrownBy(() -> persistenceService.generateAndPersist(EMPTY_INPUT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("invocation ID");
        assertThat(ownedRequestCount()).isZero();
    }

    @Test
    void rejectsAProductOutsideTheGeneratedEligibleSetEvenIfItExistsInTheDatabase() {
        var eligible = saveProduct(true);
        var outside = saveProduct(false);
        doReturn(new RecommendationGenerationResult(preparation(List.of(eligible)), "v1", MODEL_ID, null,
                List.of(new Recommendation(outside, 1, "Reason", "Fit"))))
                .when(generationService).generate(EMPTY_INPUT);

        assertThatThrownBy(() -> persistenceService.generateAndPersist(EMPTY_INPUT))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("outside the eligible catalog");
        assertThat(ownedRequestCount()).isZero();
    }

    @Test
    void rollsBackTheRequestAndAllItemsWhenTheDatabaseRejectsASecondItem() {
        var product = saveProduct(true);
        long itemsBefore = itemRepository.count();
        // Bypass Stage 3's duplicate rejection to exercise PostgreSQL's constraint and the real write transaction.
        doReturn(new RecommendationGenerationResult(preparation(List.of(product)), "v1", MODEL_ID, null,
                List.of(new Recommendation(product, 1, "First reason", "First fit"),
                        new Recommendation(product, 2, "Second reason", "Second fit"))))
                .when(generationService).generate(EMPTY_INPUT);

        assertThatThrownBy(() -> persistenceService.generateAndPersist(EMPTY_INPUT))
                .isInstanceOf(DataIntegrityViolationException.class).rootCause()
                .isInstanceOfSatisfying(SQLException.class,
                        exception -> assertThat(exception.getSQLState()).isEqualTo("23505"));
        assertThat(ownedRequestCount()).isZero();
        assertThat(itemRepository.count()).isEqualTo(itemsBefore);
    }

    private void configureModel() {
        when(chatModel.getDefaultOptions()).thenReturn(ChatOptions.builder().model(MODEL_ID).build());
    }

    private void mockRecommendations(String... items) {
        when(chatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            String modelResponse = "{\"recommendations\":[" + String.join(",", items) + "]}";
            return new ChatResponse(List.of(new Generation(new AssistantMessage(modelResponse))),
                    ChatResponseMetadata.builder().model("fixture-reported-model").build());
        });
    }

    private static String modelItem(UUID id, int rank, String reason, String suitability) {
        return """
                {"productId":"%s","rankOrder":%d,"recommendationReason":"%s","suitability":"%s"}"""
                .formatted(id, rank, reason, suitability);
    }

    private List<Map<String, Object>> items(UUID requestId) {
        return jdbc.queryForList("""
                select * from ai_recommendation_item where recommendation_request_id = ? order by rank_order
                """, requestId);
    }

    private int ownedRequestCount() {
        return jdbc.queryForObject("select count(*) from ai_recommendation_request where customer_id = ?",
                Integer.class, customerId);
    }

    private RecommendationPreparation preparation(List<Product> candidates) {
        return new RecommendationPreparation(customerId, 26, null, null, null, candidates);
    }

    private Product saveProduct(boolean active) {
        var product = new InsuranceProduct();
        product.setProductCode(UUID.randomUUID().toString());
        product.setPolicyName("Persistence Fixture Product");
        product.setPolicyType("HEALTH");
        product.setTermMonths(12);
        product.setPremiumFrequency("MONTHLY");
        product.setPremiumAmount(new BigDecimal("100.00"));
        product.setSumInsured(new BigDecimal("10000.00"));
        product.setMinEntryAge(18);
        product.setMaxEntryAge(70);
        product.setActive(active);
        var saved = productRepository.saveAndFlush(product);
        fixtureProductIds.add(saved.getProductId());
        return new Product(saved.getProductId(), saved.getProductCode(), saved.getPolicyName(), saved.getPolicyType(),
                saved.getTermMonths(), saved.getSumInsured(), saved.getPremiumFrequency(), saved.getPremiumAmount());
    }
}
