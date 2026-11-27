package com.healthdekho.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.healthdekho.entity.Policy;

public interface PolicyRepository extends JpaRepository<Policy, UUID> {

    @Query("""
            select policy from Policy policy
            join fetch policy.product
            where policy.customer.customerId = :customerId
            """)
    List<Policy> findAllForDashboard(@Param("customerId") UUID customerId);

    Optional<Policy> findByPolicyNumberAndCustomer_CustomerId(String policyNumber, UUID customerId);

    boolean existsByCustomer_CustomerIdAndProduct_ProductId(UUID customerId, UUID productId);

    @Query(value = """
            select coalesce(max(cast(substring(policy_number, :sequencePattern) as numeric)), 0)
            from customer_policy
            where policy_number like :yearPrefix
            """, nativeQuery = true)
    BigDecimal findMaxPolicySequence(@Param("yearPrefix") String yearPrefix,
            @Param("sequencePattern") String sequencePattern);
}
