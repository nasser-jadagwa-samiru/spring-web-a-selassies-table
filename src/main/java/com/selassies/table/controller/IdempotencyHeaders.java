package com.selassies.table.controller;

// The retry-safety headers, shared by both endpoints that accept a key.
final class IdempotencyHeaders {

    static final String KEY = "Idempotency-Key";
    static final String REPLAYED = "Idempotency-Replayed";
    static final String REPLAYED_VALUE = "true";

    private IdempotencyHeaders() {
    }
}
