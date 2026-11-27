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
import com.healthdekho.service.recommendation.RecommendationGenerationResult.Recommendation;
import com.healthdekho.service.recommendation.RecommendationPreparation.Product;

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
            throw new RecommendationGenerationException(Reason.PROVIDER_FAILURE,
                    "The recommendation provider could not complete the request.");
        }
        List<Recommendation> recommendations = validateResponse(response, preparation.eligibleProducts());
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
            throw new IllegalStateException("Could not encode recommendation inputs.");
        }
    }

    private List<Recommendation> validateResponse(ChatResponse response, List<Product> eligibleProducts) {
        if (response == null || response.getResults().size() != 1) {
            throw invalidResponse();
        }
        var generation = response.getResult();
        var output = generation == null ? null : generation.getOutput();
        if (output == null || output.hasToolCalls() || !StringUtils.hasText(output.getText())) {
            throw invalidResponse();
        }

        JsonNode root;
        try {
            root = responseReader.readTree(output.getText());
        } catch (JsonProcessingException exception) {
            throw invalidResponse();
        }
        JsonNode items = root.path("recommendations");
        if (!root.isObject() || root.size() != 1 || !items.isArray() || items.isEmpty()) {
            throw invalidResponse();
        }

        var unusedProducts = eligibleProducts.stream().collect(Collectors.toMap(Product::productId, Function.identity()));
        var ranks = new HashSet<Integer>();
        var recommendations = new ArrayList<Recommendation>();
        for (JsonNode item : items) {
            JsonNode rank = item.path("rankOrder");
            if (!item.isObject() || item.size() != 4 || !rank.isIntegralNumber() || !rank.canConvertToInt()
                    || rank.intValue() <= 0 || !ranks.add(rank.intValue())) {
                throw invalidResponse();
            }
            Product product = unusedProducts.remove(parseProductId(requiredText(item, "productId")));
            if (product == null) {
                throw invalidResponse();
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
            throw invalidResponse();
        }
        if (!productId.toString().equalsIgnoreCase(value)) {
            throw invalidResponse();
        }
        return productId;
    }

    private static String requiredText(JsonNode item, String field) {
        JsonNode value = item.path(field);
        if (!value.isTextual() || value.textValue().isBlank() || value.textValue().indexOf(0) >= 0) {
            throw invalidResponse();
        }
        return value.textValue().strip();
    }

    private static RecommendationGenerationException invalidResponse() {
        return new RecommendationGenerationException(Reason.INVALID_RESPONSE,
                "The recommendation provider returned an invalid response.");
    }
}
