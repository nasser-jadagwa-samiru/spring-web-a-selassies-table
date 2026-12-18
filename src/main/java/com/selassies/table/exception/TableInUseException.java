package com.selassies.table.exception;

// A table change that would strand upcoming bookings. It clashes with the current bookings and
// becomes possible once they are moved or cancelled, so it is a 409.
public class TableInUseException extends RequestRefusedException {

    public TableInUseException(ErrorCode code, String message) {
        super(code, message);
    }
}
