package com.healthdekho.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record CustomerRegistrationResponse(
        UUID customerId,
        String fullName,
        String email,
        LocalDate dateOfBirth,
        String phone,
        String customerStatus,
        Instant createdAt,
        Instant updatedAt) {
}
