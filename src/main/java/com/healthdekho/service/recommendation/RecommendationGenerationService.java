package com.healthdekho.service.recommendation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.EmptyUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.healthdekho.dto.request.RecommendationInputRequest;
import com.healthdekho.service.recommendation.RecommendationGenerationException.Reason;
import com.healthdekho.service.recommendation.RecommendationGenerationException.ValidationFailure;
import com.healthdekho.service.recommendation.RecommendationGenerationResult.Recommendation;
import com.healthdekho.service.recommendation.RecommendationPreparation.Product;

import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.services.bedrockruntime.model.StopReason;

@Slf4j
@Service
public class RecommendationGenerationService {

    private static final String PROMPT_VERSION = "v1";

    private final RecommendationInputService inputService;
    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;
    private final ObjectReader responseReader;
    private final SystemMessage systemPrompt;

    public RecommendationGenerationService(RecommendationInputService inputService, ChatModel chatModel,
            ObjectMapper objectMapper) throws IOException {
        this.inputService = inputService;
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
        this.responseReader = objectMapper.reader()
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                        DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
        var prompt = new ClassPathResource("prompts/recommendations-" + PROMPT_VERSION + ".txt");
        this.systemPrompt = new SystemMessage(prompt.getContentAsString(StandardCharsets.UTF_8));
    }

    public RecommendationGenerationResult generate(RecommendationInputRequest request) {
        RecommendationPreparation preparation = inputService.prepare(request);
        var options = chatModel.getDefaultOptions();
        String configuredModelId = options == null || !StringUtils.hasText(options.getModel())
                ? null : options.getModel();
        if (preparation.eligibleProducts().isEmpty()) {
            return new RecommendationGenerationResult(preparation, PROMPT_VERSION, configuredModelId, null, List.of());
        }
        if (configuredModelId == null) {
            throw new RecommendationGenerationException(Reason.MODEL_NOT_CONFIGURED,
                    "A Bedrock model or inference profile must be configured for recommendations.");
        }

        Prompt prompt = new Prompt(systemPrompt, new UserMessage(encodeInputs(preparation)));
        ChatResponse response;
        try {
            response = chatModel.call(prompt);
        } catch (RuntimeException exception) {
            var failure = new RecommendationGenerationException(Reason.PROVIDER_FAILURE,
                    "The recommendation provider could not complete the request.", exception);
            logFailure(failure, null);
            throw failure;
        }
        List<Recommendation> recommendations;
        try {
            recommendations = validateResponse(response, preparation.eligibleProducts());
        } catch (RecommendationGenerationException exception) {
            logFailure(exception, response);
            throw exception;
        }
        String reportedModel = response.getMetadata() == null ? null : response.getMetadata().getModel();
        return new RecommendationGenerationResult(preparation, PROMPT_VERSION, configuredModelId,
                StringUtils.hasText(reportedModel) ? reportedModel : null, recommendations);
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

    private List<Recommendation> validateResponse(ChatResponse response, List<Product> eligibleProducts) {
        if (response == null) {
            throw invalidResponse(ValidationFailure.MISSING_RESPONSE);
        }
        if (response.getResults().size() != 1) {
            throw invalidResponse(ValidationFailure.GENERATION_COUNT);
        }
        var generation = response.getResult();
        var output = generation == null ? null : generation.getOutput();
        if (output == null) {
            throw invalidResponse(ValidationFailure.MISSING_OUTPUT);
        }
        if (output.hasToolCalls()) {
            throw invalidResponse(ValidationFailure.TOOL_CALLS);
        }
        if (!StringUtils.hasText(output.getText())) {
            throw invalidResponse(ValidationFailure.BLANK_OUTPUT);
        }

        JsonNode root;
        try {
            root = responseReader.readTree(output.getText());
        } catch (JsonProcessingException exception) {
            throw new RecommendationGenerationException(ValidationFailure.JSON_PARSE, exception);
        }
        JsonNode items = root.path("recommendations");
        if (!root.isObject() || root.size() != 1 || !items.isArray() || items.isEmpty()) {
            throw invalidResponse(ValidationFailure.RECOMMENDATIONS_SHAPE);
        }

        var unusedProducts = eligibleProducts.stream().collect(Collectors.toMap(Product::productId, Function.identity()));
        var ranks = new HashSet<Integer>();
        var recommendations = new ArrayList<Recommendation>();
        for (JsonNode item : items) {
            JsonNode rank = item.path("rankOrder");
            if (!item.isObject() || item.size() != 4 || !rank.isIntegralNumber() || !rank.canConvertToInt()
                    || rank.intValue() <= 0 || !ranks.add(rank.intValue())) {
                throw invalidResponse(ValidationFailure.ITEM_OR_RANK);
            }
            Product product = unusedProducts.remove(parseProductId(requiredText(item, "productId")));
            if (product == null) {
                throw invalidResponse(ValidationFailure.UNAVAILABLE_OR_DUPLICATE_PRODUCT);
            }
            recommendations.add(new Recommendation(product, rank.intValue(),
                    requiredText(item, "recommendationReason"), requiredText(item, "suitability")));
        }
        recommendations.sort(Comparator.comparingInt(Recommendation::rankOrder));
        return recommendations;
    }

    private static UUID parseProductId(String value) {
        UUID productId;
        try {
            productId = UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new RecommendationGenerationException(ValidationFailure.PRODUCT_ID, exception);
        }
        if (!productId.toString().equalsIgnoreCase(value)) {
            throw invalidResponse(ValidationFailure.PRODUCT_ID);
        }
        return productId;
    }

    private static String requiredText(JsonNode item, String field) {
        JsonNode value = item.path(field);
        if (!value.isTextual() || value.textValue().isBlank() || value.textValue().indexOf(0) >= 0) {
            throw invalidResponse(ValidationFailure.REQUIRED_TEXT);
        }
        return value.textValue().strip();
    }

    private static RecommendationGenerationException invalidResponse(ValidationFailure failure) {
        return new RecommendationGenerationException(failure, null);
    }

    private static void logFailure(RecommendationGenerationException failure, ChatResponse response) {
        var metadata = response == null ? null : response.getMetadata();
        var usage = metadata == null ? null : metadata.getUsage();
        var outputTokens = usage == null || usage instanceof EmptyUsage ? null : usage.getCompletionTokens();
        var cause = failure.getCause();
        // Exception messages and model metadata can contain prompt or response text.
        log.warn("Recommendation generation failed (reason={}, validationFailure={}, generationCount={}, "
                        + "finishReason={}, outputTokens={}, causeType={})",
                failure.getReason(), failure.getValidationFailure(), response == null ? null : response.getResults().size(),
                safeFinishReason(response), outputTokens,
                cause == null ? null : cause.getClass().getSimpleName());
    }

    private static String safeFinishReason(ChatResponse response) {
        var generation = response == null ? null : response.getResult();
        var metadata = generation == null ? null : generation.getMetadata();
        var reason = metadata == null ? null : StopReason.fromValue(metadata.getFinishReason());
        if (reason == null) {
            return "unavailable";
        }
        return reason == StopReason.UNKNOWN_TO_SDK_VERSION ? "unknown" : reason.toString();
    }
}
