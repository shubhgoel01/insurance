package com.healthdekho.dto.response;

import java.time.LocalDate;

public record CustomerProfileResponse(String fullName, LocalDate dateOfBirth, String email, String phone) {
}
