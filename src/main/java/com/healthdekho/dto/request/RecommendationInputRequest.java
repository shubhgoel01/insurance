package com.healthdekho.dto.request;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record RecommendationInputRequest(
        @JsonDeserialize(using = DateOfBirthDeserializer.class)
        LocalDate dateOfBirth,
        @Pattern(regexp = "[^\\x00]*", message = "Insurance goals must not contain NUL characters.")
        @JsonDeserialize(using = TextDeserializer.class)
        String insuranceGoals,
        @Positive(message = "Preferred policy term in months must be positive.")
        @JsonAlias("preferredTerm")
        @JsonDeserialize(using = TermDeserializer.class)
        Integer preferredTermMonths,
        @Pattern(regexp = "[^\\x00]*", message = "Preferred insurance type must not contain NUL characters.")
        @JsonAlias("preferredType")
        @JsonDeserialize(using = TextDeserializer.class)
        String preferredInsuranceType) {

    static final class DateOfBirthDeserializer extends JsonDeserializer<LocalDate> {

        @Override
        public LocalDate deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.hasToken(JsonToken.VALUE_STRING)) {
                try {
                    return LocalDate.parse(parser.getText());
                } catch (DateTimeParseException exception) {
                    return context.reportInputMismatch(LocalDate.class, "Expected a date in YYYY-MM-DD format.");
                }
            }
            return context.reportInputMismatch(LocalDate.class, "Expected a date in YYYY-MM-DD format.");
        }
    }

    static final class TextDeserializer extends JsonDeserializer<String> {

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_STRING)) {
                return context.reportInputMismatch(String.class, "Expected a JSON string.");
            }
            return parser.getText();
        }
    }

    static final class TermDeserializer extends JsonDeserializer<Integer> {

        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Integer.class, "Expected a whole number of months.");
            }
            return parser.getIntValue();
        }
    }
}
