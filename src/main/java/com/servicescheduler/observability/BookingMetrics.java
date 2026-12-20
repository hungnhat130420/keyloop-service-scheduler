package com.servicescheduler.observability;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

/**
 * Business metrics exposed at /actuator/prometheus:
 * <ul>
 *   <li>{@code scheduler_bookings_seconds_count{outcome=...}}: bookings by outcome
 *       (confirmed, replayed, no_availability, rejected, error)</li>
 *   <li>{@code scheduler_bookings_seconds_*}: booking latency, useful to spot lock contention</li>
 * </ul>
 */
@Component
public class BookingMetrics {

    private final MeterRegistry registry;

    public BookingMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public Timer.Sample startTimer() {
        return Timer.start(registry);
    }

    public void record(Timer.Sample sample, String outcome) {
        sample.stop(Timer.builder("scheduler.bookings")
                .description("Appointment booking requests by outcome")
                .tag("outcome", outcome)
                .publishPercentileHistogram()
                .register(registry));
    }
}
