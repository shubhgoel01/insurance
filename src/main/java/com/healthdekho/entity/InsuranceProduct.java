package com.healthdekho.entity;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "insurance_product")
@Getter
@Setter
public class InsuranceProduct {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "product_code", nullable = false, columnDefinition = "text")
    private String productCode;

    @Column(name = "policy_name", nullable = false, columnDefinition = "text")
    private String policyName;

    @Column(name = "policy_type", nullable = false, columnDefinition = "text")
    private String policyType;

    @Column(name = "term_months", nullable = false)
    private int termMonths;

    @Column(name = "premium_frequency", nullable = false, columnDefinition = "text")
    private String premiumFrequency;

    @Column(name = "premium_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal premiumAmount;

    @Column(name = "sum_insured", nullable = false, precision = 19, scale = 2)
    private BigDecimal sumInsured;

    @Column(name = "min_entry_age", nullable = false)
    private int minEntryAge;

    @Column(name = "max_entry_age", nullable = false)
    private int maxEntryAge;

    @Column(name = "active", nullable = false)
    private boolean active;
}
