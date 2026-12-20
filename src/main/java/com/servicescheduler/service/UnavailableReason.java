package com.servicescheduler.service;

public enum UnavailableReason {
    NO_QUALIFIED_TECHNICIAN("No technician at this dealership is qualified for this service type"),
    NO_TECHNICIAN_AVAILABLE("All qualified technicians are busy during the requested time"),
    NO_SERVICE_BAY_AVAILABLE("All service bays are busy during the requested time");

    private final String message;

    UnavailableReason(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
