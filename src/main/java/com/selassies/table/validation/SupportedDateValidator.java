package com.selassies.table.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.LocalDate;

public class SupportedDateValidator implements ConstraintValidator<SupportedDate, LocalDate> {

    static final LocalDate EARLIEST = LocalDate.of(1, 1, 1);
    static final LocalDate LATEST = LocalDate.of(9999, 12, 31);

    // A missing date is reported by @NotNull, so it is not reported twice.
    @Override
    public boolean isValid(LocalDate date, ConstraintValidatorContext context) {
        return date == null || !(date.isBefore(EARLIEST) || date.isAfter(LATEST));
    }
}
