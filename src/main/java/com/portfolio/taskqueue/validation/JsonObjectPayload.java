package com.portfolio.taskqueue.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Exige que o {@code JsonNode} seja um objeto JSON (ex.: {@code {"to": "a@b.com"}}) e que, depois
 * de serializado, não passe de {@link #maxLength()} caracteres. {@code null} é considerado válido
 * (combine com {@code @NotNull}).
 */
@Documented
@Constraint(validatedBy = JsonObjectPayloadValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface JsonObjectPayload {

    String message() default "O payload deve ser um objeto JSON.";

    int maxLength() default 10_000;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
