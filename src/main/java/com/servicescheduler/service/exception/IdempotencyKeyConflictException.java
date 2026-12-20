package com.servicescheduler.service.exception;

/** The Idempotency-Key was already used for a different booking request. */
public class IdempotencyKeyConflictException extends RuntimeException {

    public IdempotencyKeyConflictException(String key) {
        super("Idempotency-Key '" + key + "' was already used for a different booking request");
    }
}
