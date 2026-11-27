package com.healthdekho.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.healthdekho.entity.PremiumInstallment;

public interface PremiumInstallmentRepository extends JpaRepository<PremiumInstallment, UUID> {

    @Query("""
            select installment from PremiumInstallment installment
            where installment.policy.policyId = :policyId
              and installment.policy.customer.customerId = :customerId
            order by installment.installmentNumber
            """)
    List<PremiumInstallment> findSchedule(@Param("policyId") UUID policyId, @Param("customerId") UUID customerId);

    @Query("""
            select installment from PremiumInstallment installment
            where installment.policy.policyId = :policyId
              and installment.policy.customer.customerId = :customerId
              and installment.installmentId in :installmentIds
            order by installment.dueDate, installment.installmentNumber
            """)
    List<PremiumInstallment> findSelectedForPolicy(@Param("policyId") UUID policyId, @Param("customerId") UUID customerId,
            @Param("installmentIds") Collection<UUID> installmentIds);
}
