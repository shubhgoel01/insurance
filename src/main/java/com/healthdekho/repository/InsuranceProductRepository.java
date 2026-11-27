package com.healthdekho.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.healthdekho.entity.InsuranceProduct;

public interface InsuranceProductRepository extends JpaRepository<InsuranceProduct, UUID> {

    @Query("""
            select product from InsuranceProduct product
            where product.active = true
              and not exists (
                  select 1 from Policy policy
                  where policy.product = product
                    and policy.customer.customerId = :customerId
              )
            """)
    List<InsuranceProduct> findAvailableForCustomer(@Param("customerId") UUID customerId);
}
