package com.healthdekho.service.recommendation;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.healthdekho.dto.response.RecommendationDetailResponse;
import com.healthdekho.dto.response.RecommendationHistoryResponse;
import com.healthdekho.dto.response.RecommendationResponse.RecommendedProduct;
import com.healthdekho.repository.AiRecommendationItemRepository;
import com.healthdekho.repository.AiRecommendationRequestRepository;

import lombok.RequiredArgsConstructor;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class RecommendationReadService {

    private final AiRecommendationRequestRepository requestRepository;
    private final AiRecommendationItemRepository itemRepository;

    public List<RecommendationHistoryResponse> getHistory(UUID customerId) {
        return requestRepository.findHistory(customerId);
    }

    public RecommendationDetailResponse getDetail(UUID customerId, UUID requestId) {
        var request = requestRepository.findByRecommendationRequestIdAndCustomer_CustomerId(requestId, customerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Recommendation request not found."));
        var recommendations = itemRepository.findForOwnedRequest(requestId, customerId).stream().map(item -> {
            var product = item.getProduct();
            return new RecommendedProduct(product.getProductId(), product.getProductCode(), product.getPolicyName(),
                    product.getPolicyType(), product.getTermMonths(), product.getSumInsured(), product.getPremiumFrequency(),
                    product.getPremiumAmount(), item.getRecommendationReason(), item.getSuitability(),
                    item.getRankOrder());
        }).toList();
        return new RecommendationDetailResponse(requestId, request.getInsuranceGoals(), request.getPreferredTerm(),
                request.getPreferredType(), request.getCalculatedAge(), request.getModelName(), request.getModelVersion(),
                request.getPromptVersion(), request.getRequestedAt(), recommendations);
    }
}
