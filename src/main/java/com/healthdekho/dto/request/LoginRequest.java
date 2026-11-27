package com.healthdekho.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.healthdekho.dto.request.CustomerRegistrationRequest.StrictStringDeserializer;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class LoginRequest {

    @NotBlank(message = "Email is required.")
    @Email(message = "Email must be a valid email address.")
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String email;

    @NotBlank(message = "Password is required.")
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String password;
}
