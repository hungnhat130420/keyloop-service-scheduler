package com.servicescheduler.service;

import com.servicescheduler.domain.Dealership;
import com.servicescheduler.service.exception.BookingRuleViolationException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;

/**
 * Business rules that a slot must satisfy before we look for resources:
 * it must be in the future and fit completely inside the dealership's opening hours, on one day,
 * in the dealership's own time zone.
 */
@Component
public class OpeningHoursPolicy {

    private final Clock clock;

    public OpeningHoursPolicy(Clock clock) {
        this.clock = clock;
    }

    public void validate(Dealership dealership, Instant start, Instant end) {
        if (!start.isAfter(Instant.now(clock))) {
            throw new BookingRuleViolationException("START_TIME_IN_PAST", "Appointment start time must be in the future");
        }

        ZonedDateTime localStart = start.atZone(dealership.zoneId());
        ZonedDateTime localEnd = end.atZone(dealership.zoneId());

        boolean sameDay = localStart.toLocalDate().equals(localEnd.toLocalDate());
        boolean afterOpening = !localStart.toLocalTime().isBefore(dealership.getOpenTime());
        boolean beforeClosing = !localEnd.toLocalTime().isAfter(dealership.getCloseTime());

        if (!sameDay || !afterOpening || !beforeClosing) {
            throw new BookingRuleViolationException("OUTSIDE_OPENING_HOURS",
                    "Appointment must fit within opening hours %s-%s (%s)".formatted(
                            dealership.getOpenTime(), dealership.getCloseTime(), dealership.zoneId()));
        }
    }
}
