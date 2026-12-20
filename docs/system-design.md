# System Design: Unified Service Scheduler

Scenario A (Ownership domain). Backend service layer implemented; the client layer is stubbed with an OpenAPI/Swagger UI, cURL examples and an `.http` file.

## 1. Problem

A customer wants to book a service (oil change, brakes, inspection) for a specific vehicle at a specific dealership and time. The booking is only valid if, for the **entire service duration**, the dealership has:

- a **technician who is qualified** for that service type and is not on another appointment, and
- a **service bay** that is not used by another appointment.

On success we persist an `Appointment` that links customer, vehicle, technician and bay.

The hard part is not the CRUD. It is **correctness under concurrency**: two customers who request the same last free slot at the same moment must not both get a confirmation.

## 2. Architecture

```mermaid
flowchart LR
    Client["Client<br/>(web/mobile app, Swagger UI, cURL)"]

    subgraph Service["service-scheduler (Spring Boot)"]
        direction TB
        Filter["RequestIdFilter<br/>correlation id + MDC"]
        Controller["AppointmentController<br/>REST /api/v1"]
        Facade["AppointmentService<br/>metrics, idempotency race handling"]
        Booking["BookingService<br/>@Transactional booking flow"]
        Policy["OpeningHoursPolicy<br/>time rules"]
        Availability["AvailabilityService<br/>find free technician + bay"]
        Repos["Spring Data JPA repositories"]
        Filter --> Controller --> Facade --> Booking
        Booking --> Policy
        Booking --> Availability --> Repos
        Booking --> Repos
    end

    DB[("PostgreSQL<br/>schema managed by Flyway")]
    Obs["Prometheus / Grafana<br/>log aggregation"]

    Client -->|HTTPS JSON| Filter
    Repos --> DB
    Service -.->|/actuator/prometheus, logs| Obs
```

## 3. Components

| Component | Responsibility |
| --- | --- |
| `AppointmentController` | REST endpoints, request validation (Bean Validation), maps outcomes to HTTP status codes. |
| `ApiExceptionHandler` | Turns exceptions into RFC 7807 problem responses with a stable `code` field clients can rely on. |
| `AppointmentService` | Entry point from the web layer. Records booking metrics, handles a rare idempotency-key race, cancel and read operations. |
| `BookingService` | The transactional booking flow (section 4). |
| `OpeningHoursPolicy` | Business rules on time: start in the future; slot fully inside opening hours, on one day, in the dealership's own time zone. |
| `AvailabilityService` | Finds the first free qualified technician and the first free bay for a time range. Read-only, no locking on its own. |
| Repositories | JPA access. Overlap queries use `(resource_id, start_time, end_time)` indexes. |
| `RequestIdFilter`, `BookingMetrics` | Observability (section 7). |

## 4. Data flow: booking an appointment

```mermaid
sequenceDiagram
    participant C as Client
    participant API as AppointmentController
    participant B as BookingService (one transaction)
    participant DB as PostgreSQL

    C->>API: POST /api/v1/appointments (+ Idempotency-Key)
    API->>B: book(command, key)
    B->>DB: SELECT dealership ... FOR UPDATE
    Note over B,DB: Other bookings for this dealership wait here
    B->>DB: find appointment by Idempotency-Key
    alt key already used
        B-->>API: existing appointment (replay)
        API-->>C: 200 OK
    else new request
        B->>DB: load service type, customer, vehicle
        B->>B: validate owner, future time, opening hours
        B->>DB: qualified technicians, then overlap check per technician
        B->>DB: active bays, then overlap check per bay
        alt technician and bay free
            B->>DB: INSERT appointment
            B-->>API: confirmed
            API-->>C: 201 Created + Location
        else none free
            B-->>API: NoAvailabilityException(reason)
            API-->>C: 409 Conflict {code: NO_..._AVAILABLE}
        end
    end
    Note over B,DB: COMMIT releases the lock
```

**Overlap rule.** Two ranges `[a, b)` and `[c, d)` overlap when `a < d AND c < b`. End times are exclusive, so a booking ending at 10:00 and one starting at 10:00 do not clash. Only `CONFIRMED` appointments count; cancelling frees the resources.

## 5. Concurrency strategy and trade-offs

"Check availability, then insert" is a classic race: two transactions can both see a bay as free and both insert. Options considered:

| Option | How it works | Why / why not |
| --- | --- | --- |
| **Lock the dealership row (chosen)** | `SELECT ... FOR UPDATE` on the dealership at the start of the booking transaction. | Simple, correct and deadlock-free: every booking takes exactly one lock. Bookings at *different* dealerships still run in parallel. Cost: bookings at the *same* dealership are serialised. A booking transaction takes a few milliseconds and one dealership receives few bookings per second, so this is not a bottleneck at this scale. |
| Lock candidate technician and bay rows | Lock only the resources involved. | More parallelism, but more locks per request, lock ordering is needed to avoid deadlocks, and it is harder to reason about. |
| Optimistic locking (`@Version`) + retry | Detect conflicts at commit and retry. | Good when conflicts are rare; popular slots conflict often, so many retries. |
| PostgreSQL exclusion constraint | `EXCLUDE USING gist (service_bay_id WITH =, tstzrange(start_time, end_time) WITH &&) WHERE (status = 'CONFIRMED')` | Strongest guarantee, enforced by the database itself. Not portable to H2, which the local profile uses. **Recommended as a second safety net in production** (see section 10). |

The concurrency test (`AbstractConcurrentBookingTest`) fires 12 simultaneous requests at a dealership with capacity for one appointment and asserts exactly one confirmation. It runs on H2 and, when Docker is available, on real PostgreSQL via Testcontainers.

## 6. Idempotency

Mobile networks drop responses; clients retry. A retried `POST` must not create a second booking.

- Clients send an `Idempotency-Key` header (unique per booking attempt).
- The key is stored on the appointment with a **unique constraint**.
- Inside the locked transaction, if the key exists and the payload matches, the original appointment is returned with `200 OK`. If the payload differs, `409 IDEMPOTENCY_KEY_REUSED`.
- If two requests with the same key race across *different* dealerships (different locks), the unique constraint rejects the second insert; `AppointmentService` catches that and returns the stored appointment.

## 7. Observability

| Signal | Implementation | What it answers |
| --- | --- | --- |
| Correlation id | `RequestIdFilter` reads or creates `X-Request-Id`, puts it in the log MDC and returns it in the response. | "Show me every log line for the failed request the customer reported." |
| Structured logs | Booking confirmed / rejected (with reason) / replayed / cancelled, with dealership, technician, bay and time. | Audit trail, incident analysis. |
| Business metrics | `scheduler_bookings_seconds_count{outcome}` with outcomes `confirmed`, `replayed`, `no_availability`, `rejected`, `error`; latency histogram. | Conversion and capacity problems (rising `no_availability`), lock contention (rising latency at one dealership). |
| Technical metrics | Spring Boot Actuator + Micrometer: HTTP latency and status codes, JVM, Hikari connection pool. | Saturation and errors. |
| Health | `/actuator/health/liveness` and `/readiness` for Kubernetes probes. | Is the instance able to serve traffic. |

Suggested alerts: 5xx rate above 1% for 5 minutes; p95 booking latency above 1 s; `no_availability` share suddenly doubling for a dealership; DB connection pool exhausted.

**Tracing (next step):** add `micrometer-tracing-bridge-otel` and an OTLP exporter so the request id becomes a W3C trace id that follows the call into other services (notifications, CRM).

## 8. Technology choices

| Choice | Why |
| --- | --- |
| Java 21, Spring Boot 3.5 | Mature, widely used for transactional business services; virtual-thread ready; my strongest stack. |
| PostgreSQL | Relational data with strong integrity (foreign keys, unique and check constraints), row-level locks, and exclusion constraints for time ranges. |
| Flyway | Versioned, reviewable schema migrations; the same scripts run in tests, locally and in production. |
| Spring Data JPA / Hibernate | Less boilerplate for CRUD; explicit JPQL for the overlap queries and pessimistic lock. |
| H2 (PostgreSQL mode) | Run and test without Docker. Real PostgreSQL is covered by Testcontainers. |
| springdoc-openapi | Generates the OpenAPI contract and Swagger UI from code, which acts as the stubbed client layer. |
| Micrometer + Prometheus | Vendor-neutral metrics, works with Prometheus/Grafana or Datadog. |
| JUnit 5, Mockito, AssertJ, Testcontainers | Unit tests for rules, integration tests through HTTP, concurrency tests on the real database. |
| Docker Compose | One command to start PostgreSQL and the service. |

## 9. API summary

| Method and path | Purpose | Main responses |
| --- | --- | --- |
| `POST /api/v1/appointments` | Book (header `Idempotency-Key` optional) | 201, 200 (replay), 400, 404, 409, 422 |
| `GET /api/v1/appointments/{id}` | Read | 200, 404 |
| `POST /api/v1/appointments/{id}/cancel` | Cancel, idempotent | 200, 404 |
| `GET /api/v1/availability?dealershipId&serviceTypeId&startTime` | Check without booking (point-in-time answer) | 200, 404, 422 |

Full contract: `http://localhost:8080/swagger-ui.html` or `/v3/api-docs`.

## 10. Assumptions

The brief leaves several points open. I assumed:

1. **The system assigns the technician and bay.** The customer picks dealership, service type and time; the first free qualified technician and first free bay (by id) are assigned. Customer preference for a technician is a later feature.
2. **Each service type has a fixed duration.** End time = start time + duration.
3. **Qualification is per service type**, modelled as a technician–service type mapping.
4. **One opening-hours window per dealership per day**, in the dealership's time zone; an appointment must start and end inside it. No holidays, breaks or technician shifts yet.
5. **Customers, vehicles, dealerships, technicians and bays already exist** (owned by other systems; seeded here). Authentication is out of scope; in production the customer id would come from the access token, not the request body.
6. **Times are stored in UTC** (`timestamptz`) and returned in the dealership's local offset.

## 11. Scaling and future work

- **Database safety net:** add the PostgreSQL exclusion constraints on technician and bay time ranges (Flyway migration for PostgreSQL only).
- **More throughput per dealership:** switch from the dealership lock to locking only the chosen technician and bay rows in a fixed order, or to the exclusion constraint plus retry.
- **Read scaling:** the availability endpoint is read-only and can use a read replica or a short cache per dealership and day.
- **Events:** publish `AppointmentConfirmed` / `AppointmentCancelled` through a transactional outbox to Kafka for notifications and CRM, so a broker outage never loses or duplicates an event.
- **Smarter allocation:** balance load across technicians, respect shifts and breaks, suggest the nearest free slots when the requested one is taken.
- **Security:** OAuth2 resource server; customers can only book their own vehicles.

## 12. How GenAI was used in the design phase

I used an AI assistant (Anthropic's Claude) as a design partner and as the implementing agent. The design-phase work was:

1. **Scenario choice.** I compared the four scenarios with the AI against my background (Java backend, payment systems). We chose Scenario A because its core problem, preventing double booking under concurrent requests, is the same class of problem I handled in payment flows (locking, idempotency, retries).
2. **Concurrency options.** The AI listed the options in section 5 with trade-offs. The chosen approach (single dealership lock) was picked for being simple, correct and deadlock-free at this scale, with the exclusion constraint documented as the production safety net instead of being skipped.
3. **Ambiguity.** The AI surfaced the open questions in the brief (who picks the technician, time zones, opening hours, what "real-time" means), and the assumptions in section 10 were written down instead of being left implicit.
4. **Review.** I checked the design against the acceptance criteria and against failure cases from my own production experience: client retries (idempotency), back-to-back slots (exclusive end time), and time zones.

The implementation phase and how the output was verified are described in the README, section "AI Collaboration Narrative".
