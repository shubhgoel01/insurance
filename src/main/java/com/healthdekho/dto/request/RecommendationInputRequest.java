package com.healthdekho.dto.request;

import java.time.LocalDate;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record RecommendationInputRequest(
        LocalDate dateOfBirth,
        @Pattern(regexp = "[^\\x00]*", message = "Insurance goals must not contain NUL characters.")
        String insuranceGoals,
        @Positive(message = "Preferred policy term in months must be positive.")
        Integer preferredTermMonths,
        @Pattern(regexp = "[^\\x00]*", message = "Preferred insurance type must not contain NUL characters.")
        String preferredInsuranceType) {
}
