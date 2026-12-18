package com.selassies.table.exception;

public class TableTakenException extends BookingRefusedException {

    public TableTakenException(String message) {
        super(ErrorCode.TABLE_TAKEN, message);
    }
}
