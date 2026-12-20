package com.servicescheduler.integration;

import com.servicescheduler.repository.AppointmentRepository;
import com.servicescheduler.service.AppointmentService;
import com.servicescheduler.service.BookingCommand;
import com.servicescheduler.service.exception.NoAvailabilityException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.servicescheduler.TestSlots.nextWeek;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fires many simultaneous booking requests for the same slot at a dealership that has capacity
 * for exactly one appointment (Riverside Auto: one technician, one bay). Without the dealership
 * lock, several threads would see the slot as free and double-book it.
 */
abstract class AbstractConcurrentBookingTest {

    private static final int THREADS = 12;

    @Autowired
    AppointmentService appointmentService;
    @Autowired
    AppointmentRepository appointmentRepository;

    @BeforeEach
    void cleanAppointments() {
        appointmentRepository.deleteAll();
    }

    @Test
    void exactlyOneOfManyConcurrentRequestsForTheLastSlotSucceeds() throws Exception {
        OffsetDateTime start = nextWeek(9, 0);
        BookingCommand command = new BookingCommand(1L, 1L, 2L, 1L, start);

        AtomicInteger confirmed = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit((Callable<Void>) () -> {
                    go.await();
                    try {
                        appointmentService.book(command, null);
                        confirmed.incrementAndGet();
                    } catch (NoAvailabilityException e) {
                        rejected.incrementAndGet();
                    }
                    return null;
                }));
            }
            go.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(confirmed.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(THREADS - 1);
        assertThat(appointmentRepository.count()).isEqualTo(1);
    }

    @Test
    void concurrentRetriesWithTheSameIdempotencyKeyCreateOneAppointment() throws Exception {
        OffsetDateTime start = nextWeek(11, 0);
        BookingCommand command = new BookingCommand(1L, 1L, 1L, 1L, start);

        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        List<Long> ids = java.util.Collections.synchronizedList(new ArrayList<>());
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit((Callable<Void>) () -> {
                    go.await();
                    ids.add(appointmentService.book(command, "retry-key-1").appointment().id());
                    return null;
                }));
            }
            go.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(ids).hasSize(THREADS).containsOnly(ids.get(0));
        assertThat(appointmentRepository.count()).isEqualTo(1);
    }
}
