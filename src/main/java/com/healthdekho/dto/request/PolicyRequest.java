package com.healthdekho.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record PolicyRequest(
        @NotNull(message = "Product ID is required.") UUID productId,
        @NotNull(message = "Start date is required.") LocalDate startDate) {
}
