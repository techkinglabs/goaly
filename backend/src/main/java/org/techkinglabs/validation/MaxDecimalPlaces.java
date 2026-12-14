package org.techkinglabs.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * At most {@code value} decimal places, semantically: trailing zeros do
 * not count, so 1.230 is a 2-decimal value and passes a limit of 2 while
 * 1.234 and 0.001 do not. ({@code @Digits(fraction = 2)} would reject
 * 1.230 on its raw scale.) Null passes; combine with {@code @NotNull}.
 */
@Documented
@Constraint(validatedBy = MaxDecimalPlacesValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface MaxDecimalPlaces {
    int value();

    String message() default "must have at most {value} decimal places";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
