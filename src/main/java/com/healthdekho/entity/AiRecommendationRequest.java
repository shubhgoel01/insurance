package com.healthdekho.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "ai_recommendation_request")
@Getter
@Setter
public class AiRecommendationRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "recommendation_request_id")
    private UUID recommendationRequestId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @Column(name = "insurance_goals", columnDefinition = "text")
    private String insuranceGoals;

    @Column(name = "preferred_term")
    private Integer preferredTerm;

    @Column(name = "preferred_type", columnDefinition = "text")
    private String preferredType;

    @Column(name = "calculated_age", nullable = false)
    private Integer calculatedAge;

    @Column(name = "model_name", nullable = false, columnDefinition = "text")
    private String modelName;

    @Column(name = "model_version", nullable = false, columnDefinition = "text")
    private String modelVersion;

    @Column(name = "prompt_version", nullable = false, columnDefinition = "text")
    private String promptVersion;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;
}
