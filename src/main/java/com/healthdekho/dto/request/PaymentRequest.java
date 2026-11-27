package com.healthdekho.dto.request;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.healthdekho.enums.PaymentMethod;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record PaymentRequest(
        @NotEmpty @JsonDeserialize(contentUsing = InstallmentNumberDeserializer.class)
        List<@NotNull Integer> installmentNumbers,
        @NotNull @Positive @JsonDeserialize(using = AmountDeserializer.class) BigDecimal amount,
        @NotNull @JsonDeserialize(using = MethodDeserializer.class) PaymentMethod paymentMethod) {

    static final class InstallmentNumberDeserializer extends JsonDeserializer<Integer> {

        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Integer.class, "Expected an integer installment number.");
            }
            return parser.getIntValue();
        }
    }

    static final class AmountDeserializer extends JsonDeserializer<BigDecimal> {

        @Override
        public BigDecimal deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.currentToken().isNumeric()) {
                return context.reportInputMismatch(BigDecimal.class, "Expected a numeric payment amount.");
            }
            return parser.getDecimalValue();
        }
    }

    static final class MethodDeserializer extends JsonDeserializer<PaymentMethod> {

        @Override
        public PaymentMethod deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_STRING)) {
                return context.reportInputMismatch(PaymentMethod.class, "Expected a payment method string.");
            }
            try {
                return PaymentMethod.valueOf(parser.getText());
            } catch (IllegalArgumentException exception) {
                return context.reportInputMismatch(PaymentMethod.class, "Unsupported payment method.");
            }
        }
    }
}
