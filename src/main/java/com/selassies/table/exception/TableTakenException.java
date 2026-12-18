package com.selassies.table.exception;

import com.selassies.table.dto.AlternativesResponse;

public class TableTakenException extends RequestRefusedException {

    private final transient AlternativesResponse alternatives;

    public TableTakenException(String message, AlternativesResponse alternatives) {
        super(ErrorCode.TABLE_TAKEN, message);
        this.alternatives = alternatives;
    }

    public AlternativesResponse getAlternatives() {
        return alternatives;
    }
}
