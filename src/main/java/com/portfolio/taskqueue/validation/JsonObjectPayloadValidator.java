package com.portfolio.taskqueue.validation;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class JsonObjectPayloadValidator implements ConstraintValidator<JsonObjectPayload, JsonNode> {

    private int maxLength;

    @Override
    public void initialize(JsonObjectPayload annotation) {
        this.maxLength = annotation.maxLength();
    }

    @Override
    public boolean isValid(JsonNode value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        if (!value.isObject()) {
            // inclui o caso "payload": null, que o Jackson converte em NullNode
            return false;
        }
        if (value.toString().length() > maxLength) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(
                            "O payload excede o tamanho máximo de " + maxLength + " caracteres.")
                    .addConstraintViolation();
            return false;
        }
        return true;
    }
}
