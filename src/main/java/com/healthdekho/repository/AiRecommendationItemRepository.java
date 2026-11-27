package com.healthdekho.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.healthdekho.entity.AiRecommendationItem;

public interface AiRecommendationItemRepository extends JpaRepository<AiRecommendationItem, UUID> {

    @Query("""
            select item from AiRecommendationItem item
            join fetch item.product
            join item.recommendationRequest request
            where request.recommendationRequestId = :requestId
              and request.customer.customerId = :customerId
            order by item.rankOrder asc, item.recommendationItemId asc
            """)
    List<AiRecommendationItem> findForOwnedRequest(@Param("requestId") UUID requestId,
            @Param("customerId") UUID customerId);
}
