package com.servicescheduler.web;

import com.servicescheduler.repository.AppointmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.OffsetDateTime;

import static java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME;

import static com.servicescheduler.TestSlots.nextWeek;
import static com.servicescheduler.TestSlots.yesterday;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests through HTTP, Spring, JPA and the database (H2 in PostgreSQL mode).
 * Seed data (see V2__seed_reference_data.sql):
 * Dealership 1 "Downtown Motors" 08:00-18:00: Minh (oil, brakes), Lan (oil, inspection), Tuan (brakes); Bay A, Bay B.
 * Dealership 2 "Riverside Auto" 08:00-17:00: An (oil, brakes, inspection); Bay 1.
 * Service types: 1 oil change 60m, 2 brakes 120m, 3 full inspection 180m, 4 EV battery check 90m (nobody qualified).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AppointmentApiIntegrationTest {

    static final long CUSTOMER_1 = 1, CUSTOMER_2 = 2;
    static final long VEHICLE_1 = 1;
    static final long DOWNTOWN = 1, RIVERSIDE = 2;
    static final long OIL = 1, BRAKES = 2, INSPECTION = 3, EV_CHECK = 4;

    @Autowired
    MockMvc mvc;
    @Autowired
    AppointmentRepository appointmentRepository;

    @BeforeEach
    void cleanAppointments() {
        appointmentRepository.deleteAll();
    }

    @Nested
    class Booking {

        @Test
        void confirmsAppointmentWithTechnicianAndBayForWholeDuration() throws Exception {
            OffsetDateTime start = nextWeek(9, 0);

            book(DOWNTOWN, OIL, start, null)
                    .andExpect(status().isCreated())
                    .andExpect(header().string("Location", endsWith("/api/v1/appointments/" + latestId())))
                    .andExpect(jsonPath("$.status").value("CONFIRMED"))
                    .andExpect(jsonPath("$.technicianId").value(1))
                    .andExpect(jsonPath("$.technicianName").value("Minh Tran"))
                    .andExpect(jsonPath("$.serviceBayId").value(1))
                    .andExpect(jsonPath("$.startTime").value(start.format(ISO_OFFSET_DATE_TIME)))
                    .andExpect(jsonPath("$.endTime").value(start.plusHours(1).format(ISO_OFFSET_DATE_TIME)));
        }

        @Test
        void secondBookingForSameSlotGetsTheOtherTechnicianAndBay() throws Exception {
            OffsetDateTime start = nextWeek(9, 0);
            book(DOWNTOWN, OIL, start, null).andExpect(status().isCreated());

            book(DOWNTOWN, OIL, start, null)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.technicianId").value(2))
                    .andExpect(jsonPath("$.serviceBayId").value(2));
        }

        @Test
        void onlyAssignsTechniciansQualifiedForTheServiceType() throws Exception {
            // Only Lan (id 2) can do full inspections at Downtown Motors, even though Minh (id 1) is free.
            book(DOWNTOWN, INSPECTION, nextWeek(9, 0), null)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.technicianId").value(2));
        }

        @Test
        void backToBackAppointmentsDoNotOverlap() throws Exception {
            book(RIVERSIDE, OIL, nextWeek(9, 0), null).andExpect(status().isCreated());
            book(RIVERSIDE, OIL, nextWeek(10, 0), null).andExpect(status().isCreated());
        }
    }

    @Nested
    class NoAvailability {

        @Test
        void rejectsWhenAllBaysAreBusyEvenIfATechnicianIsFree() throws Exception {
            OffsetDateTime start = nextWeek(9, 0);
            book(DOWNTOWN, OIL, start, null).andExpect(status().isCreated());        // Minh + Bay A
            book(DOWNTOWN, INSPECTION, start, null).andExpect(status().isCreated()); // Lan + Bay B

            // Tuan is free and can do brakes, but there is no bay left.
            book(DOWNTOWN, BRAKES, start, null)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("NO_SERVICE_BAY_AVAILABLE"));
        }

        @Test
        void rejectsWhenTheOnlyQualifiedTechnicianIsBusyForPartOfTheSlot() throws Exception {
            book(RIVERSIDE, BRAKES, nextWeek(9, 0), null).andExpect(status().isCreated()); // 09:00-11:00

            book(RIVERSIDE, OIL, nextWeek(10, 0), null) // 10:00-11:00 overlaps
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("NO_TECHNICIAN_AVAILABLE"));
        }

        @Test
        void rejectsWhenNoTechnicianIsQualified() throws Exception {
            book(DOWNTOWN, EV_CHECK, nextWeek(9, 0), null)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("NO_QUALIFIED_TECHNICIAN"));
        }
    }

    @Nested
    class BusinessRules {

        @Test
        void rejectsSlotThatEndsAfterClosingTime() throws Exception {
            // Riverside closes at 17:00; a 3-hour inspection at 15:00 would end at 18:00.
            book(RIVERSIDE, INSPECTION, nextWeek(15, 0), null)
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("OUTSIDE_OPENING_HOURS"));
        }

        @Test
        void rejectsStartTimeInThePast() throws Exception {
            book(DOWNTOWN, OIL, yesterday(9), null)
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("START_TIME_IN_PAST"));
        }

        @Test
        void rejectsVehicleThatDoesNotBelongToCustomer() throws Exception {
            mvc.perform(json(post("/api/v1/appointments"), body(CUSTOMER_2, VEHICLE_1, DOWNTOWN, OIL, nextWeek(9, 0))))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("VEHICLE_NOT_OWNED_BY_CUSTOMER"));
        }

        @Test
        void returns404ForUnknownDealership() throws Exception {
            book(999, OIL, nextWeek(9, 0), null)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }

        @Test
        void returns400WhenRequiredFieldIsMissing() throws Exception {
            mvc.perform(json(post("/api/v1/appointments"), """
                            {"customerId": 1, "vehicleId": 1, "dealershipId": 1, "serviceTypeId": 1}
                            """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Nested
    class Idempotency {

        @Test
        void retryWithSameKeyReturnsTheSameAppointmentAndBooksOnlyOnce() throws Exception {
            OffsetDateTime start = nextWeek(9, 0);
            book(DOWNTOWN, OIL, start, "booking-abc-1").andExpect(status().isCreated());
            long firstId = latestId();

            book(DOWNTOWN, OIL, start, "booking-abc-1")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value((int) firstId));

            assertThat(appointmentRepository.count()).isEqualTo(1);
        }

        @Test
        void reusingKeyForDifferentRequestIsRejected() throws Exception {
            book(DOWNTOWN, OIL, nextWeek(9, 0), "booking-abc-2").andExpect(status().isCreated());

            book(DOWNTOWN, OIL, nextWeek(11, 0), "booking-abc-2")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        }
    }

    @Nested
    class CancelAndQuery {

        @Test
        void cancellingFreesTheSlot() throws Exception {
            OffsetDateTime start = nextWeek(9, 0);
            book(RIVERSIDE, OIL, start, null).andExpect(status().isCreated());
            long id = latestId();
            book(RIVERSIDE, OIL, start, null).andExpect(status().isConflict());

            mvc.perform(post("/api/v1/appointments/{id}/cancel", id))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELLED"));

            book(RIVERSIDE, OIL, start, null).andExpect(status().isCreated());
        }

        @Test
        void getsAppointmentById() throws Exception {
            book(DOWNTOWN, OIL, nextWeek(9, 0), null).andExpect(status().isCreated());

            mvc.perform(get("/api/v1/appointments/{id}", latestId()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.vin").value("1HGCM82633A004352"))
                    .andExpect(jsonPath("$.dealershipName").value("Downtown Motors"));
        }

        @Test
        void availabilityReflectsExistingBookings() throws Exception {
            OffsetDateTime start = nextWeek(9, 0);
            availability(RIVERSIDE, OIL, start)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.available").value(true))
                    .andExpect(jsonPath("$.technicianId").value(4))
                    .andExpect(jsonPath("$.serviceBayId").value(3));

            book(RIVERSIDE, OIL, start, null).andExpect(status().isCreated());

            availability(RIVERSIDE, OIL, start)
                    .andExpect(jsonPath("$.available").value(false))
                    .andExpect(jsonPath("$.reason").value("NO_TECHNICIAN_AVAILABLE"));
        }

        @Test
        void everyResponseCarriesARequestId() throws Exception {
            mvc.perform(get("/api/v1/appointments/{id}", 12345))
                    .andExpect(status().isNotFound())
                    .andExpect(header().string("X-Request-Id", notNullValue()));
        }
    }

    private ResultActions book(long dealershipId, long serviceTypeId, OffsetDateTime start, String idempotencyKey)
            throws Exception {
        MockHttpServletRequestBuilder request = post("/api/v1/appointments");
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        long vehicleId = VEHICLE_1;
        return mvc.perform(json(request, body(CUSTOMER_1, vehicleId, dealershipId, serviceTypeId, start)));
    }

    private ResultActions availability(long dealershipId, long serviceTypeId, OffsetDateTime start) throws Exception {
        return mvc.perform(get("/api/v1/availability")
                .param("dealershipId", String.valueOf(dealershipId))
                .param("serviceTypeId", String.valueOf(serviceTypeId))
                .param("startTime", start.toString()));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String body(long customerId, long vehicleId, long dealershipId, long serviceTypeId,
                               OffsetDateTime start) {
        return """
                {"customerId": %d, "vehicleId": %d, "dealershipId": %d, "serviceTypeId": %d, "startTime": "%s"}
                """.formatted(customerId, vehicleId, dealershipId, serviceTypeId, start);
    }

    private long latestId() {
        return appointmentRepository.findAll().stream().mapToLong(a -> a.getId()).max().orElseThrow();
    }
}
