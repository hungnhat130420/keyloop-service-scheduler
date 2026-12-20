package com.servicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A confirmed (or later cancelled) booking that reserves one technician and one service bay
 * for the whole duration of a service.
 */
@Entity
@Table(name = "appointment")
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id")
    private Vehicle vehicle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dealership_id")
    private Dealership dealership;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_type_id")
    private ServiceType serviceType;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "technician_id")
    private Technician technician;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_bay_id")
    private ServiceBay serviceBay;

    @Column(name = "start_time", nullable = false)
    private Instant startTime;

    @Column(name = "end_time", nullable = false)
    private Instant endTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AppointmentStatus status;

    @Column(name = "idempotency_key", unique = true)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Appointment() {
    }

    public static Appointment confirmed(Customer customer, Vehicle vehicle, Dealership dealership,
                                        ServiceType serviceType, Technician technician, ServiceBay serviceBay,
                                        Instant startTime, Instant endTime, String idempotencyKey, Instant now) {
        Appointment appointment = new Appointment();
        appointment.customer = customer;
        appointment.vehicle = vehicle;
        appointment.dealership = dealership;
        appointment.serviceType = serviceType;
        appointment.technician = technician;
        appointment.serviceBay = serviceBay;
        appointment.startTime = startTime;
        appointment.endTime = endTime;
        appointment.status = AppointmentStatus.CONFIRMED;
        appointment.idempotencyKey = idempotencyKey;
        appointment.createdAt = now;
        return appointment;
    }

    /** Cancelling is idempotent: cancelling twice leaves the appointment cancelled. */
    public void cancel() {
        this.status = AppointmentStatus.CANCELLED;
    }

    public Long getId() {
        return id;
    }

    public Customer getCustomer() {
        return customer;
    }

    public Vehicle getVehicle() {
        return vehicle;
    }

    public Dealership getDealership() {
        return dealership;
    }

    public ServiceType getServiceType() {
        return serviceType;
    }

    public Technician getTechnician() {
        return technician;
    }

    public ServiceBay getServiceBay() {
        return serviceBay;
    }

    public Instant getStartTime() {
        return startTime;
    }

    public Instant getEndTime() {
        return endTime;
    }

    public AppointmentStatus getStatus() {
        return status;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
