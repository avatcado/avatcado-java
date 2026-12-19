package com.avatcado.spring;

import jakarta.validation.*;
import java.lang.annotation.*;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Opt-in blocking EORI registry check. Outages, simulated answers and uncertain evidence raise a ValidationException.
 * Null is allowed. Combine with NotBlank for mandatory fields.
 */
@Documented
@Constraint(validatedBy = RegisteredEori.Validator.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.ANNOTATION_TYPE, ElementType.PARAMETER, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RegisteredEori {
    /** Constraint message without submitted values. */
    String message() default "EORI registration could not be confirmed";
    /** Jakarta Validation groups. */
    Class<?>[] groups() default {};
    /** Jakarta Validation payload. */
    Class<? extends Payload>[] payload() default {};

    /** Validator used by Jakarta Bean Validation. */
    final class Validator implements ConstraintValidator<RegisteredEori, CharSequence> {
        private final ObjectProvider<RegistryChecks> checks;

        /** Receives the optional service from Spring's validator factory. */
        public Validator(ObjectProvider<RegistryChecks> checks) { this.checks = checks; }
        @Override public boolean isValid(CharSequence input, ConstraintValidatorContext context) {
            return input == null || RemoteConstraint.check(checks, service -> service.eori(input.toString()));
        }
    }
}
