package com.servicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalTime;
import java.time.ZoneId;

@Entity
@Table(name = "dealership")
public class Dealership {

    @Id
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "time_zone", nullable = false)
    private String timeZone;

    @Column(name = "open_time", nullable = false)
    private LocalTime openTime;

    @Column(name = "close_time", nullable = false)
    private LocalTime closeTime;

    protected Dealership() {
    }

    /** For tests and fixtures; dealerships are normally loaded from the database. */
    public static Dealership of(Long id, String name, String timeZone, LocalTime openTime, LocalTime closeTime) {
        Dealership dealership = new Dealership();
        dealership.id = id;
        dealership.name = name;
        dealership.timeZone = timeZone;
        dealership.openTime = openTime;
        dealership.closeTime = closeTime;
        return dealership;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public ZoneId zoneId() {
        return ZoneId.of(timeZone);
    }

    public LocalTime getOpenTime() {
        return openTime;
    }

    public LocalTime getCloseTime() {
        return closeTime;
    }
}
