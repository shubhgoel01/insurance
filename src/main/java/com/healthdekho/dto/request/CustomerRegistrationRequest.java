package com.healthdekho.dto.request;

import java.io.IOException;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CustomerRegistrationRequest {

    private static final String EMAIL_ATOM = "[A-Za-z0-9!#$%&'*+/=?^_\\x60{|}~-]+";
    private static final String DOMAIN_LABEL = "[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?";
    private static final String DOMAIN_SUFFIX = "(?:[A-Za-z]{2,63}|[Xx][Nn]--[A-Za-z0-9](?:[A-Za-z0-9-]{0,57}[A-Za-z0-9])?)";
    private static final String EMAIL_PATTERN = "(?=.{1,64}@)(?=.{1,254}$)" + EMAIL_ATOM + "(?:\\." + EMAIL_ATOM
            + ")*@(?:" + DOMAIN_LABEL + "\\.)+" + DOMAIN_SUFFIX;

    @NotBlank(message = "Full name is required.")
    @Pattern(regexp = "[^\\x00]*", message = "Full name must not contain NUL characters.")
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String fullName;

    @NotBlank(message = "Email is required.")
    @Pattern(regexp = EMAIL_PATTERN, message = "Enter a valid email address with a domain suffix such as .com or .in.")
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String email;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @NotNull(message = "Password is required.")
    @Pattern(regexp = "(?s)(?=.*\\p{Lu})(?=.*\\p{Ll})(?=.*\\p{Nd})(?=.*[\\p{P}\\p{S}]).{8,16}",
            message = "Use 8 to 16 characters with an uppercase letter, a lowercase letter, a digit, and a special character.")
    @JsonDeserialize(using = StrictStringDeserializer.class)
    private String password;

    @NotNull(message = "Date of birth is required.")
    @PastOrPresent(message = "Date of birth cannot be in the future.")
    private LocalDate dateOfBirth;

    @NotNull(message = "Phone number is required.")
    @Pattern(regexp = "(?:\\+91)?[6-9][0-9]{9}",
            message = "Enter a 10-digit Indian mobile number starting with 6, 7, 8 or 9, with an optional +91 prefix.")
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
