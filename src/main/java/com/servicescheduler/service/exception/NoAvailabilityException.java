package com.servicescheduler.service.exception;

import com.servicescheduler.service.UnavailableReason;

/** No qualified technician or no service bay is free for the whole requested slot. */
public class NoAvailabilityException extends RuntimeException {

    private final UnavailableReason reason;

    public NoAvailabilityException(UnavailableReason reason) {
        super(reason.message());
        this.reason = reason;
    }

    public UnavailableReason getReason() {
        return reason;
    }
}
