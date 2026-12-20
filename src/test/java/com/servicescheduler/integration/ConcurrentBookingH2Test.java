package com.servicescheduler.integration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Runs the concurrency scenarios on H2 (always runs, no Docker needed). */
@SpringBootTest
@ActiveProfiles("test")
class ConcurrentBookingH2Test extends AbstractConcurrentBookingTest {
}
