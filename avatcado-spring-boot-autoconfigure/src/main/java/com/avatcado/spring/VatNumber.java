package com.avatcado.spring;

import jakarta.validation.*;
import java.lang.annotation.*;

/**
 * Offline VAT format check. No registry lookup is performed.
 * Null is allowed. Combine with NotBlank for mandatory fields.
 */
@Documented
@Constraint(validatedBy = VatNumber.Validator.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.ANNOTATION_TYPE, ElementType.PARAMETER, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface VatNumber {
    /** Constraint message without submitted values. */
    String message() default "VAT number has an invalid format";
    /** Jakarta Validation groups. */
    Class<?>[] groups() default {};
    /** Jakarta Validation payload. */
    Class<? extends Payload>[] payload() default {};

    /** Validator used by Jakarta Bean Validation. */
    final class Validator implements ConstraintValidator<VatNumber, CharSequence> {
        @Override public boolean isValid(CharSequence input, ConstraintValidatorContext context) {
            return input == null || NumberFormats.vat(input);
        }
    }
}
