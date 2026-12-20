package com.servicescheduler.service;

import com.servicescheduler.domain.Appointment;
import com.servicescheduler.domain.Customer;
import com.servicescheduler.domain.Dealership;
import com.servicescheduler.domain.ServiceType;
import com.servicescheduler.domain.Vehicle;
import com.servicescheduler.repository.AppointmentRepository;
import com.servicescheduler.repository.CustomerRepository;
import com.servicescheduler.repository.DealershipRepository;
import com.servicescheduler.repository.ServiceTypeRepository;
import com.servicescheduler.repository.VehicleRepository;
import com.servicescheduler.service.AvailabilityService.AvailabilityResult;
import com.servicescheduler.service.exception.BookingRuleViolationException;
import com.servicescheduler.service.exception.IdempotencyKeyConflictException;
import com.servicescheduler.service.exception.NoAvailabilityException;
import com.servicescheduler.service.exception.NotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Transactional core of the booking flow.
 * <p>
 * Steps, all inside one database transaction:
 * <ol>
 *   <li>Lock the dealership row, so bookings for one dealership run one at a time.</li>
 *   <li>Return the existing appointment if this Idempotency-Key was already used (safe retries).</li>
 *   <li>Validate the request (vehicle owner, future time, opening hours).</li>
 *   <li>Find a free qualified technician and a free bay for the whole slot.</li>
 *   <li>Insert the appointment. The lock is released on commit.</li>
 * </ol>
 */
@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    private final DealershipRepository dealershipRepository;
    private final ServiceTypeRepository serviceTypeRepository;
    private final CustomerRepository customerRepository;
    private final VehicleRepository vehicleRepository;
    private final AppointmentRepository appointmentRepository;
    private final AvailabilityService availabilityService;
    private final OpeningHoursPolicy openingHoursPolicy;
    private final Clock clock;

    public BookingService(DealershipRepository dealershipRepository,
                          ServiceTypeRepository serviceTypeRepository,
                          CustomerRepository customerRepository,
                          VehicleRepository vehicleRepository,
                          AppointmentRepository appointmentRepository,
                          AvailabilityService availabilityService,
                          OpeningHoursPolicy openingHoursPolicy,
                          Clock clock) {
        this.dealershipRepository = dealershipRepository;
        this.serviceTypeRepository = serviceTypeRepository;
        this.customerRepository = customerRepository;
        this.vehicleRepository = vehicleRepository;
        this.appointmentRepository = appointmentRepository;
        this.availabilityService = availabilityService;
        this.openingHoursPolicy = openingHoursPolicy;
        this.clock = clock;
    }

    @Transactional
    public BookingOutcome book(BookingCommand command, String idempotencyKey) {
        Dealership dealership = dealershipRepository.findByIdForUpdate(command.dealershipId())
                .orElseThrow(() -> new NotFoundException("Dealership", command.dealershipId()));

        if (idempotencyKey != null) {
            Optional<Appointment> existing = appointmentRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return replay(existing.get(), command, idempotencyKey);
            }
        }

        ServiceType serviceType = serviceTypeRepository.findById(command.serviceTypeId())
                .orElseThrow(() -> new NotFoundException("Service type", command.serviceTypeId()));
        Customer customer = customerRepository.findById(command.customerId())
                .orElseThrow(() -> new NotFoundException("Customer", command.customerId()));
        Vehicle vehicle = vehicleRepository.findById(command.vehicleId())
                .orElseThrow(() -> new NotFoundException("Vehicle", command.vehicleId()));
        if (!vehicle.getCustomerId().equals(customer.getId())) {
            throw new BookingRuleViolationException("VEHICLE_NOT_OWNED_BY_CUSTOMER",
                    "Vehicle %d does not belong to customer %d".formatted(vehicle.getId(), customer.getId()));
        }

        Instant start = command.startTime().toInstant();
        Instant end = start.plus(serviceType.duration());
        openingHoursPolicy.validate(dealership, start, end);

        AvailabilityResult slot = availabilityService.findAllocation(dealership.getId(), serviceType.getId(), start, end);
        if (!slot.isAvailable()) {
            throw new NoAvailabilityException(slot.reason());
        }

        Appointment appointment = appointmentRepository.save(Appointment.confirmed(
                customer, vehicle, dealership, serviceType, slot.technician(), slot.serviceBay(),
                start, end, idempotencyKey, Instant.now(clock)));

        log.info("Appointment {} confirmed: dealership={} technician={} bay={} start={} end={}",
                appointment.getId(), dealership.getId(), slot.technician().getId(),
                slot.serviceBay().getId(), start, end);
        return new BookingOutcome(AppointmentView.from(appointment), false);
    }

    /** Used when a unique-constraint race on the Idempotency-Key is detected after commit. */
    @Transactional(readOnly = true)
    public Optional<BookingOutcome> findReplay(BookingCommand command, String idempotencyKey) {
        return appointmentRepository.findByIdempotencyKey(idempotencyKey)
                .map(existing -> replay(existing, command, idempotencyKey));
    }

    private BookingOutcome replay(Appointment existing, BookingCommand command, String idempotencyKey) {
        boolean samePayload = Objects.equals(existing.getCustomer().getId(), command.customerId())
                && Objects.equals(existing.getVehicle().getId(), command.vehicleId())
                && Objects.equals(existing.getDealership().getId(), command.dealershipId())
                && Objects.equals(existing.getServiceType().getId(), command.serviceTypeId())
                && existing.getStartTime().equals(command.startTime().toInstant());
        if (!samePayload) {
            throw new IdempotencyKeyConflictException(idempotencyKey);
        }
        log.info("Replaying appointment {} for Idempotency-Key {}", existing.getId(), idempotencyKey);
        return new BookingOutcome(AppointmentView.from(existing), true);
    }

    public record BookingOutcome(AppointmentView appointment, boolean replayed) {
    }
}
