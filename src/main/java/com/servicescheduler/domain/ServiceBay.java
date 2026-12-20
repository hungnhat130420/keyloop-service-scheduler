package com.servicescheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "service_bay")
public class ServiceBay {

    @Id
    private Long id;

    @Column(name = "dealership_id", nullable = false)
    private Long dealershipId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private boolean active;

    protected ServiceBay() {
    }

    public Long getId() {
        return id;
    }

    public Long getDealershipId() {
        return dealershipId;
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }
}
