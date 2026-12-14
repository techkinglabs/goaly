package org.techkinglabs.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.math.BigDecimal;

public class MaxDecimalPlacesValidator implements ConstraintValidator<MaxDecimalPlaces, BigDecimal> {

    private int maxPlaces;

    @Override
    public void initialize(MaxDecimalPlaces annotation) {
        this.maxPlaces = annotation.value();
    }

    @Override
    public boolean isValid(BigDecimal value, ConstraintValidatorContext context) {
        return value == null || hasAtMostDecimalPlaces(value, maxPlaces);
    }

    /** Shared with the service layer so DTO and service rules cannot drift. */
    public static boolean hasAtMostDecimalPlaces(BigDecimal value, int maxPlaces) {
        return value != null && value.stripTrailingZeros().scale() <= maxPlaces;
    }
}
