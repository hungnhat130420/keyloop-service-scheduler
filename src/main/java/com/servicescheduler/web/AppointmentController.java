package com.servicescheduler.web;

import com.servicescheduler.service.AppointmentService;
import com.servicescheduler.service.AppointmentService.AvailabilityCheck;
import com.servicescheduler.service.AppointmentView;
import com.servicescheduler.service.BookingService.BookingOutcome;
import com.servicescheduler.web.dto.CreateAppointmentRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.OffsetDateTime;

@RestController
@RequestMapping("/api/v1")
@Validated
@Tag(name = "Appointments")
public class AppointmentController {

    private final AppointmentService appointmentService;

    public AppointmentController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    @PostMapping("/appointments")
    @Operation(summary = "Book a service appointment",
            description = "Reserves a qualified technician and a service bay for the whole service duration.")
    @ApiResponse(responseCode = "201", description = "Appointment confirmed")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier request with the same Idempotency-Key")
    @ApiResponse(responseCode = "409", description = "No technician or bay available, or Idempotency-Key reused")
    @ApiResponse(responseCode = "422", description = "Business rule violated (opening hours, past time, vehicle owner)")
    public ResponseEntity<AppointmentView> book(
            @Valid @RequestBody CreateAppointmentRequest request,
            @Parameter(description = "Unique key per booking attempt; retries with the same key return the same appointment")
            @RequestHeader(value = "Idempotency-Key", required = false)
            @Pattern(regexp = "[A-Za-z0-9_-]{1,100}") String idempotencyKey) {

        BookingOutcome outcome = appointmentService.book(request.toCommand(), idempotencyKey);
        AppointmentView body = outcome.appointment();
        if (outcome.replayed()) {
            return ResponseEntity.ok(body);
        }
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(body.id()).toUri();
        return ResponseEntity.status(HttpStatus.CREATED).location(location).body(body);
    }

    @GetMapping("/appointments/{id}")
    @Operation(summary = "Get an appointment")
    public AppointmentView get(@PathVariable Long id) {
        return appointmentService.get(id);
    }

    @PostMapping("/appointments/{id}/cancel")
    @Operation(summary = "Cancel an appointment", description = "Frees the technician and bay. Safe to call twice.")
    public AppointmentView cancel(@PathVariable Long id) {
        return appointmentService.cancel(id);
    }

    @GetMapping("/availability")
    @Operation(summary = "Check availability without booking",
            description = "Point-in-time answer; the slot is only guaranteed once POST /appointments succeeds.")
    public AvailabilityCheck availability(
            @RequestParam Long dealershipId,
            @RequestParam Long serviceTypeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime startTime) {
        return appointmentService.checkAvailability(dealershipId, serviceTypeId, startTime);
    }
}
