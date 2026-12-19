package com.avatcado.spring;

import jakarta.validation.*;
import java.lang.annotation.*;

/**
 * Offline EORI format check. No registry lookup is performed.
 * Null is allowed. Combine with NotBlank for mandatory fields.
 */
@Documented
@Constraint(validatedBy = EoriNumber.Validator.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.ANNOTATION_TYPE, ElementType.PARAMETER, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface EoriNumber {
    /** Constraint message without submitted values. */
    String message() default "EORI number has an invalid format";
    /** Jakarta Validation groups. */
    Class<?>[] groups() default {};
    /** Jakarta Validation payload. */
    Class<? extends Payload>[] payload() default {};

    /** Validator used by Jakarta Bean Validation. */
    final class Validator implements ConstraintValidator<EoriNumber, CharSequence> {
        @Override public boolean isValid(CharSequence input, ConstraintValidatorContext context) {
            return input == null || NumberFormats.eori(input);
        }
    }
}
