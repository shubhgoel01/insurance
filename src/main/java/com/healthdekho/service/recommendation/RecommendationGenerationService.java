package com.healthdekho.service.recommendation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.ai.bedrock.converse.BedrockChatOptions;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.healthdekho.dto.request.RecommendationInputRequest;
import com.healthdekho.service.recommendation.RecommendationGenerationException.Reason;
import com.healthdekho.service.recommendation.RecommendationGenerationResult.Recommendation;
import com.healthdekho.service.recommendation.RecommendationPreparation.Product;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class RecommendationGenerationService {

    private static final String PROMPT_VERSION = "v1";

    private final RecommendationInputService inputService;
    private final ChatModel chatModel;
    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;
    private final BeanOutputConverter<RecommendationModelResponse> outputConverter;
    private final SystemMessage systemPrompt;

    public RecommendationGenerationService(RecommendationInputService inputService, ChatModel chatModel,
            ObjectMapper objectMapper) throws IOException {
        this.inputService = inputService;
        this.chatModel = chatModel;
        this.chatClient = ChatClient.create(this::callModel);
        this.objectMapper = objectMapper;
        var responseMapper = JsonMapper.builder()
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .withCoercionConfig(LogicalType.Textual, config -> config
                        .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
                .build();
        this.outputConverter = new BeanOutputConverter<>(RecommendationModelResponse.class, responseMapper, text -> text);
        var prompt = new ClassPathResource("prompts/recommendations-" + PROMPT_VERSION + ".txt");
        this.systemPrompt = new SystemMessage(prompt.getContentAsString(StandardCharsets.UTF_8));
    }

    public RecommendationGenerationResult generate(RecommendationInputRequest request) {
        RecommendationPreparation preparation = inputService.prepare(request);
        var defaults = chatModel.getDefaultOptions();
        String configuredModelId = defaults == null ? null : defaults.getModel();
        if (preparation.eligibleProducts().isEmpty()) {
            return new RecommendationGenerationResult(preparation, PROMPT_VERSION, configuredModelId, List.of());
        }
        if (!StringUtils.hasText(configuredModelId)) {
            throw new RecommendationGenerationException(Reason.MODEL_NOT_CONFIGURED,
                    "A Bedrock model or inference profile must be configured for recommendations.");
        }

        var options = BedrockChatOptions.builder()
                .model(configuredModelId)
                .temperature(defaults.getTemperature())
                .maxTokens(1000)
                .internalToolExecutionEnabled(false)
                .build();
        var prompt = new Prompt(List.of(systemPrompt, new UserMessage(encodeInputs(preparation))), options);
        RecommendationModelResponse response;
        try {
            response = chatClient.prompt(prompt).call().entity(outputConverter);
        } catch (RecommendationGenerationException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw failure(Reason.INVALID_RESPONSE, "The recommendation provider returned an invalid response.",
                    exception);
        }
        return new RecommendationGenerationResult(preparation, PROMPT_VERSION, configuredModelId,
                validateRecommendations(response, preparation.eligibleProducts()));
    }

    private ChatResponse callModel(Prompt prompt) {
        try {
            return chatModel.call(prompt);
        } catch (RuntimeException exception) {
            throw failure(Reason.PROVIDER_FAILURE, "The recommendation provider could not complete the request.",
                    exception);
        }
    }

    private String encodeInputs(RecommendationPreparation preparation) {
        var data = new LinkedHashMap<String, Object>();
        data.put("calculatedAge", preparation.calculatedAge());
        if (preparation.insuranceGoals() != null) {
            data.put("insuranceGoals", preparation.insuranceGoals());
        }
        if (preparation.preferredTermMonths() != null) {
            data.put("preferredTermMonths", preparation.preferredTermMonths());
        }
        if (preparation.preferredInsuranceType() != null) {
            data.put("preferredInsuranceType", preparation.preferredInsuranceType());
        }
        data.put("eligibleProducts", preparation.eligibleProducts());
        try {
            return objectMapper.writeValueAsString(data);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not encode recommendation inputs.", exception);
        }
    }

    private static List<Recommendation> validateRecommendations(RecommendationModelResponse response,
            List<Product> eligibleProducts) {
        if (response == null || response.recommendations() == null || response.recommendations().isEmpty()) {
            throw invalidResponse();
        }

        var unusedProducts = eligibleProducts.stream().collect(Collectors.toMap(Product::productId, Function.identity()));
        var ranks = new HashSet<Integer>();
        var recommendations = new ArrayList<Recommendation>();
        for (var item : response.recommendations()) {
            if (item == null || item.productId() == null || item.rankOrder() <= 0 || !ranks.add(item.rankOrder())
                    || !hasValidText(item.recommendationReason()) || !hasValidText(item.suitability())) {
                throw invalidResponse();
            }
            Product product = unusedProducts.remove(item.productId());
            if (product == null) {
                throw invalidResponse();
            }
            recommendations.add(new Recommendation(product, item.rankOrder(),
                    item.recommendationReason().strip(), item.suitability().strip()));
        }
        recommendations.sort(Comparator.comparingInt(Recommendation::rankOrder));
        return recommendations;
    }

    private static boolean hasValidText(String value) {
        return value != null && !value.isBlank() && value.indexOf(0) < 0;
    }

    private static RecommendationGenerationException invalidResponse() {
        return failure(Reason.INVALID_RESPONSE, "The recommendation provider returned an invalid response.", null);
    }

    private static RecommendationGenerationException failure(Reason reason, String message, Throwable cause) {
        log.warn("Recommendation generation failed (reason={}, causeType={})", reason,
                cause == null ? null : cause.getClass().getSimpleName());
        return new RecommendationGenerationException(reason, message, cause);
    }
}
