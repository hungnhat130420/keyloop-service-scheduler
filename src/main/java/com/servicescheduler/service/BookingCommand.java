package com.servicescheduler.service;

import java.time.OffsetDateTime;

public record BookingCommand(Long customerId,
                             Long vehicleId,
                             Long dealershipId,
                             Long serviceTypeId,
                             OffsetDateTime startTime) {
}
