package com.servicescheduler.service;

import com.servicescheduler.domain.ServiceBay;
import com.servicescheduler.domain.Technician;
import com.servicescheduler.repository.AppointmentRepository;
import com.servicescheduler.repository.ServiceBayRepository;
import com.servicescheduler.repository.TechnicianRepository;
import com.servicescheduler.service.AvailabilityService.AvailabilityResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AvailabilityServiceTest {

    private static final Instant START = Instant.parse("2030-03-04T02:00:00Z");
    private static final Instant END = START.plusSeconds(3600);

    @Mock
    TechnicianRepository technicianRepository;
    @Mock
    ServiceBayRepository serviceBayRepository;
    @Mock
    AppointmentRepository appointmentRepository;
    @InjectMocks
    AvailabilityService availabilityService;

    @Test
    void reportsNoQualifiedTechnicianWithoutCheckingBays() {
        when(technicianRepository.findQualified(1L, 9L)).thenReturn(List.of());

        AvailabilityResult result = availabilityService.findAllocation(1L, 9L, START, END);

        assertThat(result.isAvailable()).isFalse();
        assertThat(result.reason()).isEqualTo(UnavailableReason.NO_QUALIFIED_TECHNICIAN);
        verify(serviceBayRepository, never()).findByDealershipIdAndActiveTrueOrderByIdAsc(any());
    }

    @Test
    void skipsBusyTechnicianAndPicksNextFreeOne() {
        Technician busy = technician(1L);
        Technician free = technician(2L);
        ServiceBay bay = bay(10L);
        when(technicianRepository.findQualified(1L, 1L)).thenReturn(List.of(busy, free));
        when(appointmentRepository.technicianBusy(1L, START, END)).thenReturn(true);
        when(appointmentRepository.technicianBusy(2L, START, END)).thenReturn(false);
        when(serviceBayRepository.findByDealershipIdAndActiveTrueOrderByIdAsc(1L)).thenReturn(List.of(bay));
        when(appointmentRepository.serviceBayBusy(eq(10L), any(), any())).thenReturn(false);

        AvailabilityResult result = availabilityService.findAllocation(1L, 1L, START, END);

        assertThat(result.isAvailable()).isTrue();
        assertThat(result.technician()).isSameAs(free);
        assertThat(result.serviceBay()).isSameAs(bay);
    }

    @Test
    void reportsAllTechniciansBusy() {
        Technician busy = technician(1L);
        when(technicianRepository.findQualified(1L, 1L)).thenReturn(List.of(busy));
        when(appointmentRepository.technicianBusy(1L, START, END)).thenReturn(true);

        AvailabilityResult result = availabilityService.findAllocation(1L, 1L, START, END);

        assertThat(result.reason()).isEqualTo(UnavailableReason.NO_TECHNICIAN_AVAILABLE);
    }

    @Test
    void reportsAllBaysBusyEvenWhenTechnicianIsFree() {
        Technician free = technician(1L);
        ServiceBay busyBay = bay(10L);
        when(technicianRepository.findQualified(1L, 1L)).thenReturn(List.of(free));
        when(appointmentRepository.technicianBusy(1L, START, END)).thenReturn(false);
        when(serviceBayRepository.findByDealershipIdAndActiveTrueOrderByIdAsc(1L)).thenReturn(List.of(busyBay));
        when(appointmentRepository.serviceBayBusy(10L, START, END)).thenReturn(true);

        AvailabilityResult result = availabilityService.findAllocation(1L, 1L, START, END);

        assertThat(result.reason()).isEqualTo(UnavailableReason.NO_SERVICE_BAY_AVAILABLE);
    }

    private static Technician technician(Long id) {
        Technician technician = mock(Technician.class);
        when(technician.getId()).thenReturn(id);
        return technician;
    }

    private static ServiceBay bay(Long id) {
        ServiceBay bay = mock(ServiceBay.class);
        when(bay.getId()).thenReturn(id);
        return bay;
    }
}
