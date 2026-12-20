package com.servicescheduler.service;

import com.servicescheduler.domain.ServiceBay;
import com.servicescheduler.domain.Technician;
import com.servicescheduler.repository.AppointmentRepository;
import com.servicescheduler.repository.ServiceBayRepository;
import com.servicescheduler.repository.TechnicianRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Finds a technician and a service bay that are both free for the whole slot.
 * <p>
 * This class does not lock anything. On its own it gives a point-in-time answer (used by the
 * availability endpoint). {@link BookingService} calls it while holding the dealership lock, which
 * makes "check then insert" safe against concurrent bookings.
 */
@Service
public class AvailabilityService {

    private final TechnicianRepository technicianRepository;
    private final ServiceBayRepository serviceBayRepository;
    private final AppointmentRepository appointmentRepository;

    public AvailabilityService(TechnicianRepository technicianRepository,
                               ServiceBayRepository serviceBayRepository,
                               AppointmentRepository appointmentRepository) {
        this.technicianRepository = technicianRepository;
        this.serviceBayRepository = serviceBayRepository;
        this.appointmentRepository = appointmentRepository;
    }

    public AvailabilityResult findAllocation(Long dealershipId, Long serviceTypeId, Instant start, Instant end) {
        List<Technician> qualified = technicianRepository.findQualified(dealershipId, serviceTypeId);
        if (qualified.isEmpty()) {
            return AvailabilityResult.unavailable(UnavailableReason.NO_QUALIFIED_TECHNICIAN);
        }

        Optional<Technician> technician = qualified.stream()
                .filter(t -> !appointmentRepository.technicianBusy(t.getId(), start, end))
                .findFirst();
        if (technician.isEmpty()) {
            return AvailabilityResult.unavailable(UnavailableReason.NO_TECHNICIAN_AVAILABLE);
        }

        Optional<ServiceBay> bay = serviceBayRepository.findByDealershipIdAndActiveTrueOrderByIdAsc(dealershipId)
                .stream()
                .filter(b -> !appointmentRepository.serviceBayBusy(b.getId(), start, end))
                .findFirst();
        if (bay.isEmpty()) {
            return AvailabilityResult.unavailable(UnavailableReason.NO_SERVICE_BAY_AVAILABLE);
        }

        return AvailabilityResult.available(technician.get(), bay.get());
    }

    public record AvailabilityResult(Technician technician, ServiceBay serviceBay, UnavailableReason reason) {

        static AvailabilityResult available(Technician technician, ServiceBay serviceBay) {
            return new AvailabilityResult(technician, serviceBay, null);
        }

        static AvailabilityResult unavailable(UnavailableReason reason) {
            return new AvailabilityResult(null, null, reason);
        }

        public boolean isAvailable() {
            return reason == null;
        }
    }
}
