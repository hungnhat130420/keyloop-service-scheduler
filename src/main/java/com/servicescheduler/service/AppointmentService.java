package com.servicescheduler.service;

import com.servicescheduler.domain.Appointment;
import com.servicescheduler.domain.Dealership;
import com.servicescheduler.domain.ServiceType;
import com.servicescheduler.observability.BookingMetrics;
import com.servicescheduler.repository.AppointmentRepository;
import com.servicescheduler.repository.DealershipRepository;
import com.servicescheduler.repository.ServiceTypeRepository;
import com.servicescheduler.service.AvailabilityService.AvailabilityResult;
import com.servicescheduler.service.BookingService.BookingOutcome;
import com.servicescheduler.service.exception.BookingRuleViolationException;
import com.servicescheduler.service.exception.IdempotencyKeyConflictException;
import com.servicescheduler.service.exception.NoAvailabilityException;
import com.servicescheduler.service.exception.NotFoundException;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;

/**
 * Entry point for the web layer. Adds metrics around booking and handles the rare race where two
 * requests with the same Idempotency-Key for different dealerships commit at the same time
 * (the database unique constraint rejects the second one).
 */
@Service
public class AppointmentService {

    private static final Logger log = LoggerFactory.getLogger(AppointmentService.class);

    private final BookingService bookingService;
    private final AvailabilityService availabilityService;
    private final OpeningHoursPolicy openingHoursPolicy;
    private final AppointmentRepository appointmentRepository;
    private final DealershipRepository dealershipRepository;
    private final ServiceTypeRepository serviceTypeRepository;
    private final BookingMetrics metrics;

    public AppointmentService(BookingService bookingService,
                              AvailabilityService availabilityService,
                              OpeningHoursPolicy openingHoursPolicy,
                              AppointmentRepository appointmentRepository,
                              DealershipRepository dealershipRepository,
                              ServiceTypeRepository serviceTypeRepository,
                              BookingMetrics metrics) {
        this.bookingService = bookingService;
        this.availabilityService = availabilityService;
        this.openingHoursPolicy = openingHoursPolicy;
        this.appointmentRepository = appointmentRepository;
        this.dealershipRepository = dealershipRepository;
        this.serviceTypeRepository = serviceTypeRepository;
        this.metrics = metrics;
    }

    public BookingOutcome book(BookingCommand command, String idempotencyKey) {
        Timer.Sample sample = metrics.startTimer();
        String outcome = "error";
        try {
            BookingOutcome result = bookWithIdempotencyRaceHandling(command, idempotencyKey);
            outcome = result.replayed() ? "replayed" : "confirmed";
            return result;
        } catch (NoAvailabilityException e) {
            outcome = "no_availability";
            log.info("Booking rejected: {} (dealership={}, serviceType={}, start={})",
                    e.getReason(), command.dealershipId(), command.serviceTypeId(), command.startTime());
            throw e;
        } catch (BookingRuleViolationException | IdempotencyKeyConflictException | NotFoundException e) {
            outcome = "rejected";
            log.info("Booking rejected: {}", e.getMessage());
            throw e;
        } finally {
            metrics.record(sample, outcome);
        }
    }

    private BookingOutcome bookWithIdempotencyRaceHandling(BookingCommand command, String idempotencyKey) {
        try {
            return bookingService.book(command, idempotencyKey);
        } catch (DataIntegrityViolationException e) {
            if (idempotencyKey == null) {
                throw e;
            }
            return bookingService.findReplay(command, idempotencyKey).orElseThrow(() -> e);
        }
    }

    @Transactional(readOnly = true)
    public AvailabilityCheck checkAvailability(Long dealershipId, Long serviceTypeId, OffsetDateTime startTime) {
        Dealership dealership = dealershipRepository.findById(dealershipId)
                .orElseThrow(() -> new NotFoundException("Dealership", dealershipId));
        ServiceType serviceType = serviceTypeRepository.findById(serviceTypeId)
                .orElseThrow(() -> new NotFoundException("Service type", serviceTypeId));
        Instant start = startTime.toInstant();
        Instant end = start.plus(serviceType.duration());
        openingHoursPolicy.validate(dealership, start, end);

        AvailabilityResult result = availabilityService.findAllocation(dealershipId, serviceTypeId, start, end);
        return new AvailabilityCheck(
                result.isAvailable(),
                start.atZone(dealership.zoneId()).toOffsetDateTime(),
                end.atZone(dealership.zoneId()).toOffsetDateTime(),
                result.isAvailable() ? result.technician().getId() : null,
                result.isAvailable() ? result.serviceBay().getId() : null,
                result.isAvailable() ? null : result.reason());
    }

    @Transactional(readOnly = true)
    public AppointmentView get(Long id) {
        return AppointmentView.from(findAppointment(id));
    }

    @Transactional
    public AppointmentView cancel(Long id) {
        Appointment appointment = findAppointment(id);
        appointment.cancel();
        log.info("Appointment {} cancelled", id);
        return AppointmentView.from(appointment);
    }

    private Appointment findAppointment(Long id) {
        return appointmentRepository.findById(id).orElseThrow(() -> new NotFoundException("Appointment", id));
    }

    public record AvailabilityCheck(boolean available,
                                    OffsetDateTime startTime,
                                    OffsetDateTime endTime,
                                    Long technicianId,
                                    Long serviceBayId,
                                    UnavailableReason reason) {
    }
}
