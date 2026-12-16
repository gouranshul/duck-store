package com.dh.duckstore.shared.web;

import com.dh.duckstore.shared.enums.Labeled;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The string must be one of the labels of a {@link Labeled} enum, ignoring case.
 * Null is valid here; combine with {@code @NotNull}. The error message lists the allowed values.
 */
@Documented
@Constraint(validatedBy = OneOf.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface OneOf {

    Class<? extends Labeled> value();

    String message() default "must be one of the allowed values";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OneOf, String> {

        private Set<String> allowed;
        private String allowedList;

        @Override
        public void initialize(OneOf annotation) {
            Labeled[] values = annotation.value().getEnumConstants();
            if (values == null) {
                throw new IllegalArgumentException(annotation.value() + " must be an enum");
            }
            allowed = Arrays.stream(values).map(v -> v.label().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
            allowedList = Arrays.stream(values).map(Labeled::label).collect(Collectors.joining(", "));
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null || allowed.contains(value.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate("must be one of " + allowedList).addConstraintViolation();
            return false;
        }
    }
}
