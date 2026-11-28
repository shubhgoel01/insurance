package com.healthdekho.service.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.fasterxml.jackson.core.io.JsonEOFException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthdekho.dto.request.RecommendationInputRequest;
import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.repository.InsuranceProductRepository;
import com.healthdekho.service.recommendation.RecommendationGenerationException.Reason;
import com.healthdekho.service.recommendation.RecommendationGenerationException.ValidationFailure;
import com.healthdekho.service.recommendation.RecommendationGenerationResult.Recommendation;
import com.healthdekho.service.recommendation.RecommendationPreparation.Product;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class RecommendationGenerationServiceTests {

    private static final UUID CUSTOMER_ID = UUID.fromString("10000000-0000-0000-0000-000000000000");
    private static final UUID FIRST_ID = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID SECOND_ID = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final Product FIRST = new Product(FIRST_ID, "A1", "Family cover", "HEALTH", 12,
            new BigDecimal("10000.00"), "MONTHLY", new BigDecimal("100.50"));
    private static final Product SECOND = new Product(SECOND_ID, "A2", "Longer cover", "HEALTH", 24,
            new BigDecimal("20000.00"), "QUARTERLY", new BigDecimal("300.00"));
    private static final List<Product> CATALOG = List.of(FIRST, SECOND);
    private static final RecommendationInputRequest EMPTY_REQUEST = new RecommendationInputRequest(null, null, null, null);
    private static final String CONFIGURED_MODEL = "test-inference-profile";

    @Mock
    private RecommendationInputService inputService;

    @Mock
    private ChatModel chatModel;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void returnsValidatedRanksWithOriginalCatalogValuesAndAvailableMetadata() throws Exception {
        when(inputService.prepare(EMPTY_REQUEST)).thenReturn(prepare(CATALOG));
        configureModel();
        when(chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(
                List.of(new Generation(new AssistantMessage(response(
                        item(FIRST_ID, 3), item(SECOND_ID, 1))))),
                ChatResponseMetadata.builder().model("test-provider-model").build()));

        var result = service().generate(EMPTY_REQUEST);

        assertThat(result.promptVersion()).isEqualTo("v1");
        assertThat(result.configuredModelId()).isEqualTo(CONFIGURED_MODEL);
        assertThat(result.reportedModel()).isEqualTo("test-provider-model");
        assertThat(result.recommendations()).extracting(Recommendation::rankOrder).containsExactly(1, 3);
        assertThat(result.recommendations()).extracting(Recommendation::product).containsExactly(SECOND, FIRST);
        assertThat(result.recommendations().getFirst().recommendationReason()).isEqualTo("Reason");
        assertThat(result.recommendations().getFirst().suitability()).isEqualTo("Suitable");
    }

    @ParameterizedTest
    @MethodSource("invalidResponses")
    void rejectsInvalidModelResponsesAsAWhole(String body) throws Exception {
        when(inputService.prepare(EMPTY_REQUEST)).thenReturn(prepare(CATALOG));
        configureModel();
        when(chatModel.call(any(Prompt.class))).thenReturn(chatResponse(body));
        var service = service();

        assertRejected(() -> service.generate(EMPTY_REQUEST), Reason.INVALID_RESPONSE);
    }

    static Stream<String> invalidResponses() {
        String validItem = item(FIRST_ID, 1);
        return Stream.of(
                response(item(UUID.fromString("20000000-0000-0000-0000-000000000003"), 1)),
                response(validItem, item(FIRST_ID, 2)),
                response(validItem, item(SECOND_ID, 1)),
                response(item(FIRST_ID, 0)),
                response(item(FIRST_ID, -1)),
                response(validItem.replace("\"rankOrder\":1", "\"rankOrder\":1.5")),
                response(validItem.replace("\"rankOrder\":1", "\"rankOrder\":2147483648")),
                response(validItem.replace("\"rankOrder\":1", "\"rankOrder\":\"1\"")),
                response(validItem.replace("\"recommendationReason\":\"Reason\",", "")),
                response(validItem.replace("\"Reason\"", "\" \"")),
                response(validItem.replace(",\"suitability\":\"Suitable\"", "")),
                response(validItem.replace("\"Suitable\"", "\" \"")),
                response(validItem.replace("\"Suitable\"", "\"\\u0000\"")),
                response(validItem.replace("\"Reason\"", "1")),
                response(validItem.replace("\"rankOrder\":1", "\"rankOrder\":1,\"premiumAmount\":0")),
                response(validItem.replace("\"rankOrder\":1", "\"rankOrder\":1,\"rankOrder\":2")),
                response(validItem.replace(FIRST_ID.toString(), "not-a-uuid")),
                response(), "", " ", "{incomplete", "null", "[]", "{}",
                response(validItem) + "{}", "```json\n" + response(validItem) + "\n```");
    }

    @Test
    void rejectsMissingOrAmbiguousGenerations(CapturedOutput output) throws Exception {
        when(inputService.prepare(EMPTY_REQUEST)).thenReturn(prepare(CATALOG));
        configureModel();
        var answer = new Generation(new AssistantMessage(response(item(FIRST_ID, 1))));
        when(chatModel.call(any(Prompt.class))).thenReturn(null, new ChatResponse(List.of()),
                new ChatResponse(List.of(answer, answer)));
        var service = service();

        assertRejected(() -> service.generate(EMPTY_REQUEST), Reason.INVALID_RESPONSE);
        assertRejected(() -> service.generate(EMPTY_REQUEST), Reason.INVALID_RESPONSE);
        assertRejected(() -> service.generate(EMPTY_REQUEST), Reason.INVALID_RESPONSE);
        assertThat(output.getAll()).contains(
                "validationFailure=MISSING_RESPONSE, generationCount=null",
                "validationFailure=GENERATION_COUNT, generationCount=0",
                "validationFailure=GENERATION_COUNT, generationCount=2");
    }

    @Test
    void recordsTruncationMetadataAndPreservesTheParsingCause(CapturedOutput output) throws Exception {
        var request = new RecommendationInputRequest(null, "private customer goal marker", null, null);
        when(inputService.prepare(request)).thenReturn(
                new RecommendationPreparation(CUSTOMER_ID, 35, request.insuranceGoals(), null, null, CATALOG));
        configureModel();
        when(chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(
                List.of(new Generation(new AssistantMessage(
                        "{\"recommendations\":[{\"recommendationReason\":\"private response marker\""),
                        ChatGenerationMetadata.builder().finishReason("max_tokens").build())),
                ChatResponseMetadata.builder().usage(new DefaultUsage(120, 300, 420)).build()));

        var service = service();

        assertThatThrownBy(() -> service.generate(request))
                .isInstanceOfSatisfying(RecommendationGenerationException.class, exception -> {
                    assertThat(exception.getReason()).isEqualTo(Reason.INVALID_RESPONSE);
                    assertThat(exception.getValidationFailure()).isEqualTo(ValidationFailure.JSON_PARSE);
                    assertThat(exception).hasMessage("The recommendation provider returned an invalid response.")
                            .hasCauseInstanceOf(JsonEOFException.class);
                });
        assertThat(output.getAll())
                .contains("reason=INVALID_RESPONSE, validationFailure=JSON_PARSE, generationCount=1, "
                        + "finishReason=max_tokens, outputTokens=300, causeType=JsonEOFException")
                .doesNotContain("private response marker", "private customer goal marker", "Caused by:");
    }

    @Test
    void distinguishesValidJsonWithAnInvalidShapeAndRedactsUnknownFinishReasons(CapturedOutput output)
            throws Exception {
        when(inputService.prepare(EMPTY_REQUEST)).thenReturn(prepare(CATALOG));
        configureModel();
        when(chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(
                new Generation(new AssistantMessage(response()),
                        ChatGenerationMetadata.builder().finishReason("private metadata marker\nextra line").build()))));
        var service = service();

        assertThatThrownBy(() -> service.generate(EMPTY_REQUEST))
                .isInstanceOfSatisfying(RecommendationGenerationException.class, exception -> {
                    assertThat(exception.getReason()).isEqualTo(Reason.INVALID_RESPONSE);
                    assertThat(exception.getValidationFailure()).isEqualTo(ValidationFailure.RECOMMENDATIONS_SHAPE);
                    assertThat(exception).hasNoCause();
                });
        assertThat(output.getAll())
                .contains("validationFailure=RECOMMENDATIONS_SHAPE, generationCount=1, "
                        + "finishReason=unknown, outputTokens=null")
                .doesNotContain("private metadata marker", "extra line");
    }

    @Test
    void skipsTheModelWhenThereAreNoEligibleProducts() throws Exception {
        when(inputService.prepare(EMPTY_REQUEST)).thenReturn(prepare(List.of()));

        var result = service().generate(EMPTY_REQUEST);

        assertThat(result.recommendations()).isEmpty();
        assertThat(result.reportedModel()).isNull();
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void reportsMissingConfigurationBeforeCallingBedrock() throws Exception {
        when(inputService.prepare(EMPTY_REQUEST)).thenReturn(prepare(CATALOG));
        var service = service();

        assertRejected(() -> service.generate(EMPTY_REQUEST), Reason.MODEL_NOT_CONFIGURED);
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void preservesTheProviderCauseWithoutLoggingRawProviderDetails(CapturedOutput output) throws Exception {
        when(inputService.prepare(EMPTY_REQUEST)).thenReturn(prepare(CATALOG));
        configureModel();
        var rootCause = new IOException("private upstream cause marker");
        var providerFailure = new IllegalStateException("private upstream exception marker", rootCause);
        when(chatModel.call(any(Prompt.class))).thenThrow(providerFailure);
        var service = service();

        assertThatThrownBy(() -> service.generate(EMPTY_REQUEST))
                .isInstanceOfSatisfying(RecommendationGenerationException.class, exception -> {
                    assertThat(exception.getReason()).isEqualTo(Reason.PROVIDER_FAILURE);
                    assertThat(exception).hasMessage("The recommendation provider could not complete the request.")
                            .hasCause(providerFailure).hasRootCause(rootCause);
                });
        assertThat(output.getAll())
                .contains("reason=PROVIDER_FAILURE, validationFailure=null, generationCount=null, "
                        + "finishReason=unavailable, outputTokens=null, causeType=IllegalStateException")
                .doesNotContain("private upstream exception marker", "private upstream cause marker", "Caused by:");
    }

    @Test
    void sendsOnlyPreparedDataIncludingFallbackAgeAndSuppliedPreferences() throws Exception {
        var customerRepository = mock(CustomerRepository.class);
        var productRepository = mock(InsuranceProductRepository.class);
        var customer = new Customer();
        customer.setDateOfBirth(LocalDate.of(1990, 11, 28));
        when(customerRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(customer));
        var product = new InsuranceProduct();
        product.setProductId(FIRST_ID);
        product.setProductCode(FIRST.productCode());
        product.setPolicyName(FIRST.policyName());
        product.setPolicyType(FIRST.policyType());
        product.setTermMonths(FIRST.termMonths());
        product.setSumInsured(FIRST.sumInsured());
        product.setPremiumFrequency(FIRST.premiumFrequency());
        product.setPremiumAmount(FIRST.premiumAmount());
        when(productRepository.findAvailableForCustomer(CUSTOMER_ID)).thenReturn(List.of(product));
        configureModel();
        when(chatModel.call(any(Prompt.class))).thenReturn(chatResponse(response(item(FIRST_ID, 1))));
        var clock = Clock.fixed(Instant.parse("2026-11-27T12:00:00Z"), ZoneOffset.UTC);
        var preparation = new RecommendationInputService(customerRepository, productRepository, clock);
        var service = new RecommendationGenerationService(preparation, chatModel, objectMapper);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(CUSTOMER_ID, null, List.of()));
        SecurityContextHolder.setContext(context);
        try {
            var request = new RecommendationInputRequest(null, "Family coverage\nwith \"quoted\" preferences",
                    18, null);
            var result = service.generate(request);

            var captor = ArgumentCaptor.forClass(Prompt.class);
            verify(chatModel).call(captor.capture());
            Prompt prompt = captor.getValue();
            assertThat(prompt.getSystemMessage().getText()).contains("Use only the product IDs");
            String userText = prompt.getUserMessage().getText();
            assertThat(userText).doesNotContain(CUSTOMER_ID.toString(), "1990-11-28");
            var data = objectMapper.readTree(userText);
            assertThat(data.path("calculatedAge").intValue()).isEqualTo(35);
            assertThat(data.path("insuranceGoals").textValue()).isEqualTo(request.insuranceGoals());
            assertThat(data.path("preferredTermMonths").intValue()).isEqualTo(18);
            assertThat(data.has("preferredInsuranceType")).isFalse();
            assertThat(data.path("eligibleProducts").size()).isEqualTo(1);
            assertThat(data.path("eligibleProducts").get(0).path("productId").textValue())
                    .isEqualTo(FIRST_ID.toString());
            assertThat(data.path("eligibleProducts").get(0).path("premiumAmount").decimalValue())
                    .isEqualByComparingTo(FIRST.premiumAmount());
            assertThat(data.path("eligibleProducts").get(0).path("sumInsured").decimalValue())
                    .isEqualByComparingTo(FIRST.sumInsured());
            assertThat(result.reportedModel()).isNull();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void onlyIncludesOptionalPreferencesThatTheCustomerSupplies() throws Exception {
        var request = new RecommendationInputRequest(null, null, null, "HEALTH");
        when(inputService.prepare(request)).thenReturn(new RecommendationPreparation(CUSTOMER_ID, 42, null, null,
                "HEALTH", CATALOG));
        configureModel();
        when(chatModel.call(any(Prompt.class))).thenReturn(chatResponse(response(item(FIRST_ID, 1))));

        service().generate(request);

        var captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(captor.capture());
        var data = objectMapper.readTree(captor.getValue().getUserMessage().getText());
        assertThat(data.has("insuranceGoals")).isFalse();
        assertThat(data.has("preferredTermMonths")).isFalse();
        assertThat(data.path("preferredInsuranceType").textValue()).isEqualTo("HEALTH");
    }

    private void configureModel() {
        when(chatModel.getDefaultOptions()).thenReturn(ChatOptions.builder().model(CONFIGURED_MODEL).build());
    }

    private RecommendationGenerationService service() throws Exception {
        return new RecommendationGenerationService(inputService, chatModel, objectMapper);
    }

    private static RecommendationPreparation prepare(List<Product> catalog) {
        return new RecommendationPreparation(CUSTOMER_ID, 35, null, null, null, catalog);
    }

    private static ChatResponse chatResponse(String body) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(body))));
    }

    private static String response(String... items) {
        return "{\"recommendations\":[" + String.join(",", items) + "]}";
    }

    private static String item(UUID id, int rank) {
        return """
                {"productId":"%s","rankOrder":%d,"recommendationReason":"Reason","suitability":"Suitable"}"""
                .formatted(id, rank);
    }

    private static void assertRejected(Runnable action, Reason reason) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(RecommendationGenerationException.class,
                exception -> assertThat(exception.getReason()).isEqualTo(reason));
    }
}
