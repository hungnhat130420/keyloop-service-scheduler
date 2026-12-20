package com.servicescheduler.repository;

import com.servicescheduler.domain.Appointment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    Optional<Appointment> findByIdempotencyKey(String idempotencyKey);

    /**
     * Two time ranges [a, b) and [c, d) overlap when a < d and c < b.
     * Back-to-back bookings (one ends at 10:00, the next starts at 10:00) do not overlap.
     */
    @Query("""
            select count(a) > 0 from Appointment a
            where a.technician.id = :technicianId
              and a.status = com.servicescheduler.domain.AppointmentStatus.CONFIRMED
              and a.startTime < :end and a.endTime > :start
            """)
    boolean technicianBusy(@Param("technicianId") Long technicianId,
                           @Param("start") Instant start,
                           @Param("end") Instant end);

    @Query("""
            select count(a) > 0 from Appointment a
            where a.serviceBay.id = :serviceBayId
              and a.status = com.servicescheduler.domain.AppointmentStatus.CONFIRMED
              and a.startTime < :end and a.endTime > :start
            """)
    boolean serviceBayBusy(@Param("serviceBayId") Long serviceBayId,
                           @Param("start") Instant start,
                           @Param("end") Instant end);
}
