package com.selassies.table.exception;

// A request refused for a reason the client can act on. Each subclass maps to one status, and
// code tells the cases apart where one status has several causes.
public abstract class RequestRefusedException extends RuntimeException {

    private final ErrorCode code;

    protected RequestRefusedException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }
}
