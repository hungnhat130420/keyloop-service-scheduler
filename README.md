# Unified Service Scheduler

Backend service for **Keyloop Scenario A**: book a vehicle service appointment that reserves a **qualified technician** and a **service bay** for the whole service duration, without double booking, even under concurrent requests.

- Design: [`docs/system-design.md`](docs/system-design.md) (architecture diagram, data flow, concurrency trade-offs, observability, assumptions)
- Stack: Java 21, Spring Boot 3.5, PostgreSQL 16, Flyway, Spring Data JPA, springdoc-openapi, Micrometer/Prometheus, JUnit 5, Mockito, Testcontainers

## Features

- `POST /api/v1/appointments`: books the first free qualified technician and free bay, or returns `409` with the reason (`NO_QUALIFIED_TECHNICIAN`, `NO_TECHNICIAN_AVAILABLE`, `NO_SERVICE_BAY_AVAILABLE`).
- **No double booking:** the booking transaction locks the dealership row (`SELECT ... FOR UPDATE`), so check-then-insert is atomic per dealership. Verified by a concurrency test with 12 parallel requests.
- **Idempotent retries:** `Idempotency-Key` header; a retry returns the same appointment (`200`) instead of booking twice.
- **Business rules:** start in the future; fits inside dealership opening hours in the dealership's time zone; vehicle must belong to the customer.
- `GET /api/v1/availability`: check a slot without booking. `GET /api/v1/appointments/{id}`, `POST /api/v1/appointments/{id}/cancel`.
- Errors as RFC 7807 problem JSON with a stable `code`.
- Observability: `X-Request-Id` correlation id in every log line, booking outcome metrics at `/actuator/prometheus`, health probes.

## Prerequisites

- JDK 21. If your default `java` is a newer version (for example 25+), point `JAVA_HOME` to JDK 21 first; Gradle 8.14 cannot run on newer JDKs.
  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21...'   # Windows PowerShell
  ```
- Docker (for PostgreSQL and the Testcontainers test). Without Docker you can still run the app and most tests on H2.

The Gradle wrapper is included; no Gradle install needed. On Windows use `.\gradlew.bat` instead of `./gradlew`.

## Run

**Option 1: PostgreSQL in Docker (recommended)**

```bash
docker compose up -d postgres
./gradlew bootRun
```

**Option 2: everything in Docker**

```bash
docker compose --profile app up --build
```

**Option 3: no Docker (in-memory H2)**

```bash
./gradlew bootRun --args='--spring.profiles.active=local'
```

Then open:

- Swagger UI: http://localhost:8080/swagger-ui.html
- OpenAPI contract: http://localhost:8080/v3/api-docs
- Health: http://localhost:8080/actuator/health
- Metrics: http://localhost:8080/actuator/prometheus

Flyway creates the schema and seeds demo data on start-up (`src/main/resources/db/migration`).

### Demo data

| Dealership | Opening hours (Asia/Ho_Chi_Minh) | Technicians (qualified for) | Bays |
| --- | --- | --- | --- |
| 1 Downtown Motors | 08:00–18:00 | 1 Minh (oil, brakes), 2 Lan (oil, inspection), 3 Tuan (brakes) | Bay A, Bay B |
| 2 Riverside Auto | 08:00–17:00 | 4 An (oil, brakes, inspection) | Bay 1 |

Service types: 1 Oil change (60 min), 2 Brake service (120 min), 3 Full inspection (180 min), 4 EV battery check (90 min, nobody qualified). Customer 1 owns vehicles 1 and 2; customer 2 owns vehicle 3.

## Try it with cURL

Use a future weekday. Times include the offset; the response is in the dealership's local time.

```bash
# Is the slot free?
curl "http://localhost:8080/api/v1/availability?dealershipId=2&serviceTypeId=1&startTime=2027-01-11T09:00:00%2B07:00"

# Book it
curl -i -X POST http://localhost:8080/api/v1/appointments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: demo-001" \
  -d '{"customerId":1,"vehicleId":1,"dealershipId":2,"serviceTypeId":1,"startTime":"2027-01-11T09:00:00+07:00"}'
# -> 201 Created, technician 4 (An), bay 3

# Same request again (client retry) -> 200 OK, same appointment id
# Same slot without the key -> 409 {"code":"NO_TECHNICIAN_AVAILABLE"}

# Cancel, which frees the slot
curl -X POST http://localhost:8080/api/v1/appointments/1/cancel
```

More requests: [`http/requests.http`](http/requests.http).

Example error:

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "All service bays are busy during the requested time",
  "code": "NO_SERVICE_BAY_AVAILABLE"
}
```

## Test

```bash
./gradlew test
```

| Test | What it proves |
| --- | --- |
| `OpeningHoursPolicyTest` | Time rules: past start, before opening, after closing, across midnight, dealership time zone vs UTC. |
| `AvailabilityServiceTest` | Allocation logic with mocks: skips busy technicians, reports the right reason when no technician or bay is free. |
| `AppointmentApiIntegrationTest` | Full HTTP flow on H2: assignment, qualification, back-to-back slots, every 4xx case, idempotent retry, key reuse, cancel frees the slot, availability endpoint, request id header. |
| `ConcurrentBookingH2Test` | 12 parallel requests for the last slot produce exactly 1 booking; 12 parallel retries with one key produce 1 appointment. |
| `ConcurrentBookingPostgresTest` | Same concurrency scenarios on real PostgreSQL (Testcontainers). Skipped automatically if Docker is not running. |

Test report: `build/reports/tests/test/index.html`.

## Project structure

```
src/main/java/com/servicescheduler
├── config/          Clock and OpenAPI beans
├── domain/          JPA entities (Appointment, Technician, ServiceBay, ...)
├── repository/      Spring Data repositories, overlap queries, dealership lock
├── service/         Booking flow, availability, opening-hours rules, exceptions
├── observability/   Request id filter, booking metrics
└── web/             REST controller, DTOs, error handler
src/main/resources/db/migration   Flyway schema and seed data
docs/system-design.md             System design document
```

## AI Collaboration Narrative

### Strategy

I used Anthropic's **Claude** as the implementing agent and design partner, and kept the decisions and the verification with me. My approach was to give the AI a narrow, explicit brief rather than "build Scenario A":

1. **Fix the constraints first.** Java 21 / Spring Boot 3 / PostgreSQL (my production stack), backend layer only, and the non-negotiable requirement: no double booking under concurrent requests, proven by a test.
2. **Design before code.** I had the AI produce the design document first (architecture, data flow, concurrency options with trade-offs, assumptions), reviewed it, and only then moved on to implementation.
3. **Build in layers.** Schema and seed data, then domain and repositories, then the transactional booking flow, then the API and error contract, then tests and observability. Each layer was reviewed before the next.

### How I verified and refined the output

- **Ran the full test suite** and read the tests to check they test the right behaviour, not just that they pass.
- **Concurrency was the key risk**, so I required a test that fires parallel requests at a dealership with capacity for exactly one booking and asserts exactly one confirmation, and the same test against real PostgreSQL through Testcontainers.
- **Checked edge cases from my payment-system experience** that AI-generated code often misses: client retries (added `Idempotency-Key` with a unique constraint and payload check), back-to-back slots (exclusive end time in the overlap query), time zones (rules evaluated in the dealership's zone, stored in UTC), and lazy-loading outside a transaction (`open-in-view` disabled, read models built inside the transaction).
- **Exercised the API manually** with Swagger UI and cURL: happy path, each 409 and 422 case, retry, cancel.
- **Re-ran everything on a second machine (Windows, JVM in Asia/Ho_Chi_Minh, Docker Engine 29).** 14 tests failed, and the investigation found three real issues the first environment had hidden:
  1. **Time-zone bug in the app.** `hibernate.jdbc.time_zone: UTC` made Hibernate read the `TIME` opening-hours columns as UTC and shift them into the JVM zone, so 08:00–18:00 became 15:00–01:00 and normal bookings were rejected with 422. It passed before only because that JVM ran in UTC. Fix: removed the setting; appointment times are `Instant` in `timestamptz`, so they are unaffected.
  2. **Brittle assertion in a test.** It compared `OffsetDateTime.toString()` (`09:00+07:00`) with the API's ISO output (`09:00:00+07:00`). Fix: compare using `ISO_OFFSET_DATE_TIME`.
  3. **PostgreSQL tests silently skipped.** Testcontainers 1.21.3 uses Docker API 1.32, which Docker Engine 29 rejects, so `disabledWithoutDocker` treated Docker as absent. Fix: pinned Testcontainers 1.21.4. All 33 tests now run, including the concurrency tests on real PostgreSQL.

  Lesson: a green test suite in one environment is not proof. A skipped test looks like a passing one unless you read the report.
- **Reviewed the trade-offs instead of accepting the first answer.** The dealership-level lock serialises bookings per dealership; I kept it because it is simple and deadlock-free at this scale, and documented the PostgreSQL exclusion constraint as the production safety net.

### Ensuring final quality

- Business rules isolated in small classes (`OpeningHoursPolicy`, `AvailabilityService`) with unit tests; the transactional flow covered by integration tests.
- Schema integrity enforced in the database too (foreign keys, unique and check constraints), not only in Java.
- Consistent error contract with machine-readable codes; correlation id and metrics for production support.
- Assumptions written down in the design document so reviewers can challenge them.

### What I learned

AI is very fast at producing a plausible service, but plausible is not correct: the risky parts (concurrency, retries, time zones) only become trustworthy once there is a test that would fail if they were wrong. Directing the AI with explicit constraints and verifying with targeted tests was more effective than reviewing large amounts of generated code line by line.
