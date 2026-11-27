package com.healthdekho.dto.request;

import java.io.IOException;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CustomerRegistrationRequest {

    @NotBlank(message = "Full name is required.")
    @Pattern(regexp = "[^\\x00]*", message = "Full name must not contain NUL characters.")
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String fullName;

    @NotBlank(message = "Email is required.")
    @Email(message = "Email must be a valid email address.")
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String email;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @NotBlank(message = "Password is required.")
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String password;

    @NotNull(message = "Date of birth is required.")
    @PastOrPresent(message = "Date of birth cannot be in the future.")
    private LocalDate dateOfBirth;

    @Pattern(regexp = "[^\\x00]*", message = "Phone must not contain NUL characters.")
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String phone;

    public static final class StrictStringDeserializer extends JsonDeserializer<String> {

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_STRING)) {
                return context.reportInputMismatch(String.class, "Expected a JSON string.");
            }
            return parser.getText();
        }
    }
}
