package com.servicescheduler.service.exception;

/** The request is well-formed but breaks a business rule (e.g. outside opening hours). */
public class BookingRuleViolationException extends RuntimeException {

    private final String code;

    public BookingRuleViolationException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
