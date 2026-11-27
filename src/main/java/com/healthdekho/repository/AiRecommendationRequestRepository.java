package com.healthdekho.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.healthdekho.dto.response.RecommendationHistoryResponse;
import com.healthdekho.entity.AiRecommendationRequest;

public interface AiRecommendationRequestRepository extends JpaRepository<AiRecommendationRequest, UUID> {

    @Query("""
            select new com.healthdekho.dto.response.RecommendationHistoryResponse(
                request.recommendationRequestId, request.calculatedAge, request.requestedAt)
            from AiRecommendationRequest request
            where request.customer.customerId = :customerId
            order by request.requestedAt desc, request.recommendationRequestId asc
            """)
    List<RecommendationHistoryResponse> findHistory(@Param("customerId") UUID customerId);

    Optional<AiRecommendationRequest> findByRecommendationRequestIdAndCustomer_CustomerId(UUID requestId, UUID customerId);
}
