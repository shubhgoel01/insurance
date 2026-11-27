package com.healthdekho.service.recommendation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.healthdekho.config.BedrockModelConfigurationException;
import com.healthdekho.config.BedrockModelMetadataProperties;
import com.healthdekho.dto.request.RecommendationInputRequest;
import com.healthdekho.entity.AiRecommendationItem;
import com.healthdekho.entity.AiRecommendationRequest;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.repository.AiRecommendationItemRepository;
import com.healthdekho.repository.AiRecommendationRequestRepository;
import com.healthdekho.repository.CustomerRepository;
import com.healthdekho.repository.InsuranceProductRepository;
import com.healthdekho.service.recommendation.RecommendationGenerationResult.Recommendation;
import com.healthdekho.service.recommendation.RecommendationPreparation.Product;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RecommendationPersistenceService {

    private final RecommendationGenerationService generationService;
    private final BedrockModelMetadataProperties metadataProperties;
    private final CustomerRepository customerRepository;
    private final InsuranceProductRepository productRepository;
    private final AiRecommendationRequestRepository requestRepository;
    private final AiRecommendationItemRepository itemRepository;
    private final TransactionTemplate transactionTemplate;

    public PersistedRecommendation generateAndPersist(RecommendationInputRequest input) {
        var metadata = metadataProperties.requireForPersistence();
        Instant requestedAt = Instant.now();
        var generation = generationService.generate(input);
        if (!metadata.id().equals(generation.configuredModelId())) {
            throw new BedrockModelConfigurationException(
                    "Recommendation metadata does not match the configured Bedrock invocation ID.");
        }
        return transactionTemplate.execute(transaction -> persist(generation, metadata, requestedAt));
    }

    private PersistedRecommendation persist(RecommendationGenerationResult generation,
            BedrockModelMetadataProperties metadata, Instant requestedAt) {
        var preparation = generation.preparation();
        var eligibleIds = preparation.eligibleProducts().stream().map(Product::productId).collect(Collectors.toSet());
        var recommendedIds = generation.recommendations().stream()
                .map(recommendation -> recommendation.product().productId())
                .collect(Collectors.toSet());
        if (!eligibleIds.containsAll(recommendedIds)) {
            throw new IllegalStateException("A recommended product was outside the eligible catalog.");
        }

        var customer = customerRepository.findById(preparation.customerId())
                .orElseThrow(() -> new IllegalStateException("The authenticated customer profile no longer exists."));
        var products = productRepository.findAllById(recommendedIds).stream()
                .collect(Collectors.toMap(InsuranceProduct::getProductId, Function.identity()));
        if (products.size() != recommendedIds.size()) {
            throw new IllegalStateException("A recommended product no longer exists.");
        }

        var request = new AiRecommendationRequest();
        request.setCustomer(customer);
        request.setInsuranceGoals(preparation.insuranceGoals());
        request.setPreferredTerm(preparation.preferredTermMonths());
        request.setPreferredType(preparation.preferredInsuranceType());
        request.setCalculatedAge(preparation.calculatedAge());
        request.setModelName(metadata.name());
        request.setModelVersion(metadata.version());
        request.setPromptVersion(generation.promptVersion());
        request.setRequestedAt(requestedAt);
        var saved = requestRepository.save(request);

        var items = generation.recommendations().stream().map(recommendation -> {
            var item = new AiRecommendationItem();
            item.setRecommendationRequest(saved);
            item.setProduct(products.get(recommendation.product().productId()));
            item.setRankOrder(recommendation.rankOrder());
            item.setRecommendationReason(recommendation.recommendationReason());
            item.setSuitability(recommendation.suitability());
            item.setSelectedForRegistration(false);
            return item;
        }).toList();
        if (!items.isEmpty()) {
            itemRepository.saveAllAndFlush(items);
        }
        var persistedItems = generation.recommendations().stream()
                .map(recommendation -> new PersistedItem(
                        products.get(recommendation.product().productId()).getProductId(), recommendation))
                .toList();
        return new PersistedRecommendation(saved.getRecommendationRequestId(), generation, persistedItems);
    }

    public record PersistedRecommendation(
            UUID requestId, RecommendationGenerationResult generation, List<PersistedItem> items) {
    }

    public record PersistedItem(UUID productId, Recommendation recommendation) {
    }
}
