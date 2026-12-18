package com.selassies.table.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// A date with an ordinary four-digit year. JSON can carry years such as +999999999, which
// Java reads but cannot add a sitting to, so they are refused as malformed input.
@Documented
@Constraint(validatedBy = SupportedDateValidator.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface SupportedDate {

    String message() default "must have a four-digit year, from 0001-01-01 to 9999-12-31";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
