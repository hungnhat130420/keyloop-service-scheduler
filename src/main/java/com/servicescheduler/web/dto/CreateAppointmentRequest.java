package com.servicescheduler.web.dto;

import com.servicescheduler.service.BookingCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.OffsetDateTime;

public record CreateAppointmentRequest(
        @NotNull @Positive Long customerId,
        @NotNull @Positive Long vehicleId,
        @NotNull @Positive Long dealershipId,
        @NotNull @Positive Long serviceTypeId,
        @NotNull
        @Schema(description = "Desired start time, ISO-8601 with offset", example = "2027-01-11T09:00:00+07:00")
        OffsetDateTime startTime) {

    public BookingCommand toCommand() {
        return new BookingCommand(customerId, vehicleId, dealershipId, serviceTypeId, startTime);
    }
}
