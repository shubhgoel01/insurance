package com.healthdekho.repository;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.healthdekho.entity.Payment;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    @Query("""
            select payment from Payment payment
            join payment.installment installment
            where installment.policy.policyId = :policyId
              and installment.policy.customer.customerId = :customerId
            order by payment.createdAt desc, payment.transactionReference asc
            """)
    List<Payment> findPolicyHistory(@Param("policyId") UUID policyId, @Param("customerId") UUID customerId);

    @Query("""
            select payment from Payment payment
            join payment.installment installment
            where installment.policy.policyId = :policyId
              and installment.policy.customer.customerId = :customerId
              and installment.installmentId = :installmentId
            order by payment.createdAt desc, payment.transactionReference asc
            """)
    List<Payment> findInstallmentHistory(@Param("policyId") UUID policyId, @Param("customerId") UUID customerId,
            @Param("installmentId") UUID installmentId);

    @Query("""
            select distinct installment.installmentId from Payment payment
            join payment.installment installment
            where installment.policy.policyId = :policyId
              and installment.policy.customer.customerId = :customerId
              and installment.installmentId in :installmentIds
              and payment.paymentDate > installment.gracePeriodEndDate
            """)
    Set<UUID> findInstallmentIdsWithLatePayments(@Param("policyId") UUID policyId, @Param("customerId") UUID customerId,
            @Param("installmentIds") Collection<UUID> installmentIds);
}
