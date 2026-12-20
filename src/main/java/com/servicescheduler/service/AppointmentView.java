package com.servicescheduler.service;

import com.servicescheduler.domain.Appointment;
import com.servicescheduler.domain.AppointmentStatus;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * Read model of an appointment. Built inside the transaction so lazy associations are loaded,
 * and returned to the web layer as plain data.
 */
public record AppointmentView(Long id,
                              AppointmentStatus status,
                              Long customerId,
                              String customerName,
                              Long vehicleId,
                              String vin,
                              Long dealershipId,
                              String dealershipName,
                              String serviceTypeCode,
                              Long technicianId,
                              String technicianName,
                              Long serviceBayId,
                              String serviceBayName,
                              OffsetDateTime startTime,
                              OffsetDateTime endTime,
                              Instant createdAt) {

    public static AppointmentView from(Appointment a) {
        ZoneId zone = a.getDealership().zoneId();
        return new AppointmentView(
                a.getId(),
                a.getStatus(),
                a.getCustomer().getId(),
                a.getCustomer().getFullName(),
                a.getVehicle().getId(),
                a.getVehicle().getVin(),
                a.getDealership().getId(),
                a.getDealership().getName(),
                a.getServiceType().getCode(),
                a.getTechnician().getId(),
                a.getTechnician().getFullName(),
                a.getServiceBay().getId(),
                a.getServiceBay().getName(),
                a.getStartTime().atZone(zone).toOffsetDateTime(),
                a.getEndTime().atZone(zone).toOffsetDateTime(),
                a.getCreatedAt());
    }
}
