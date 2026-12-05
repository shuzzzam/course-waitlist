# CourseWaitlist | Interview design
**Decision brief · one course offering · Java 25 / Spring MVC / JPA / local H2**

One offering has two seats. Alice and Ben take them. Chen and Devi request seats in that order. When Alice drops, Chen moves into the freed seat in the same transaction. If Chen has lost the prerequisite, the service removes Chen from the queue and promotes Devi. This example drives the API, schema and tests below.

## 1. Boundary and assumptions

| Concern | Decision |
|---|---|
| Service boundary | Accept a learner’s enrollment request or drop an enrolled learner. Promotion is an internal consequence of a drop. |
| Fallback | No starter accompanied the assignment text. The requested Spring Boot application uses one process and local, memory-only H2. |
| Eligibility | A seeded learner has one server-owned Boolean indicating completion of the prerequisite. Read it at first admission and again at promotion. Clients submit only the learner ID. |
| Ineligible head | Remove each ineligible learner encountered before the first eligible learner. If all fail, clear the queue and leave the seat open. Someone removed may reapply after qualifying, at the tail. |
| Eligibility changes | The API owns no prerequisite-update operation. Fixture changes between transactions simulate revocation. Existing enrolled learners retain their seats. A retry returns the existing registration even if eligibility changed. |
| Identity and lifetime | Positive 64-bit learner IDs. One active registration per offering and learner. Dropping ends that registration. A later enrollment starts a new registration. |
| Queue order | Increasing database-generated registration ID among WAITLISTED rows. The offering lock establishes admission order for concurrent arrivals. Gaps are harmless. Network arrival time gives no ordering guarantee. |
| Failure and concurrency | A single transaction commits the entire command. Retried enrollments are idempotent while active. A repeated drop returns a conflict and makes no mutation. |
| Operational scope | Bound to loopback, seeded at startup, reset on process exit. Swagger and H2 Console support local inspection. Identity, catalog, history and deployment are outside this feature. |

## 2. Architecture and domain rules

**RegistrationController → RegistrationService → DefaultRegistrationService → Spring Data repositories → H2.** The controller validates transport inputs. The service locks the offering before reading membership or capacity. EnrollmentRules decides admission and queue traversal. RegistrationMapper constructs immutable responses. ApiErrors maps domain and transport errors at the HTTP boundary.

```mermaid
classDiagram
  class RegistrationController
  class RegistrationService {
    <<interface>>
    +enroll(long) EnrollmentResponse
    +drop(long) DropResponse
  }
  class DefaultRegistrationService
  class EnrollmentRules
  class RegistrationMapper
  class EnrollmentRequest
  class EnrollmentResponse
  class DropResponse
  class Offering
  class Learner
  class Registration
  RegistrationController --> EnrollmentRequest
  RegistrationController --> RegistrationService
  RegistrationService <|.. DefaultRegistrationService
  DefaultRegistrationService --> EnrollmentRules
  DefaultRegistrationService --> RegistrationMapper
  DefaultRegistrationService --> RegistrationRepository
  DefaultRegistrationService --> OfferingRepository
  DefaultRegistrationService --> LearnerRepository
  RegistrationMapper --> EnrollmentResponse
  RegistrationMapper --> DropResponse
  Registration "*" --> "1" Offering
  Registration "*" --> "1" Learner
```

**Invariants.** With capacity C and enrolled count E, every committed command preserves 0 ≤ E ≤ C. One membership row has exactly one status. New admission increments E only when E < C. A drop decrements E once and promotes at most one eligible learner. Identity and uniqueness constraints protect membership even when a caller retries. Available seats are derived, so there is no second counter to reconcile.

**Enrollment transaction.** Lock offering 1. Resolve the learner or return 404. If an active row exists, return its status unchanged. Otherwise reject a failed prerequisite. Count enrolled rows under the lock, insert ENROLLED or WAITLISTED, and return the result. A replay never moves a learner to the back of the queue.

**Drop transaction.** Lock the same offering and resolve the learner. Require an ENROLLED row. Delete it, load waitlisted rows with their learners in FIFO order, remove the ineligible prefix, then promote the first eligible row. Unvisited rows keep their positions. An exception rolls back the deletion, removals and promotion together.

**Concurrency.** JPA PESSIMISTIC_WRITE maps the parent lookup to a database row lock held through commit. READ_COMMITTED gives each subsequent query visibility of the preceding holder’s commit. All registration writers must acquire that lock first. The assessment has one offering, so command writes serialize. Virtual threads help with blocking I/O but do not increase the throughput of a single locked row. Prerequisite edits in this exercise occur between commands. A future concurrent editor must join the same lock protocol.

**LLD choices.** Record DTOs define the wire contract. A pure rule class makes both decisions independently testable. A promotion plan records the ineligible prefix length and whether a successor exists. Exhaustive switch expressions and type patterns classify domain and transport errors. Constructor injection separates persistence from orchestration. A manual mapper suffices for three response fields. A fixed prerequisite gives no reason to introduce interchangeable strategies, a factory, or a builder.

## 3. Persistence

| Table | Columns and constraints | Access path |
|---|---|---|
| offering | id BIGINT PK, CHECK(id = 1); capacity INTEGER NOT NULL CHECK(capacity > 0) | PK locates the transaction lock. |
| learner | id BIGINT PK CHECK(id > 0); prerequisite_met BOOLEAN NOT NULL | PK resolves eligibility. |
| registration | id BIGINT GENERATED BY DEFAULT AS IDENTITY PK; offering_id BIGINT NOT NULL FK → offering.id; learner_id BIGINT NOT NULL FK → learner.id; status VARCHAR(16) NOT NULL CHECK IN ('ENROLLED','WAITLISTED'); UNIQUE(offering_id, learner_id) | Unique pair supports replay detection. Composite index (offering_id, status, id) supports counting and ordered queue reads. |

```mermaid
erDiagram
  OFFERING ||--o{ REGISTRATION : contains
  LEARNER ||--o{ REGISTRATION : holds
  OFFERING {
    bigint id PK
    integer capacity
  }
  LEARNER {
    bigint id PK
    boolean prerequisite_met
  }
  REGISTRATION {
    bigint id PK
    bigint offering_id FK
    bigint learner_id FK
    varchar status
  }
```

## 4. HTTP contract

Base URL `http://localhost:8080`. Both commands target the singleton offering. No authentication or query parameters. Success responses use application/json. Clients can send `Accept: application/json, application/problem+json`. Infrastructure surfaces are Swagger UI at /swagger-ui.html, its specification at /v3/api-docs, and the H2 Console at /h2-console.

### POST /api/offering/registrations

Send `Content-Type: application/json`. Body is an object with a required positive integer learnerId. On a fresh database, learners 1–4 meet the prerequisite and learner 5 does not.

```json
{"learnerId":1}
```

| Situation | HTTP | Response body |
|---|---:|---|
| Seat available | 201 | `{"learnerId":1,"status":"ENROLLED","created":true}` |
| Full, learner 3 arrives next | 201 | `{"learnerId":3,"status":"WAITLISTED","created":true}` |
| Same request retried while waiting | 200 | `{"learnerId":3,"status":"WAITLISTED","created":false}` |

400 for missing, malformed or invalid input; 404 for unknown learner; 409 for unmet prerequisite on a new request or concurrent lock conflict; 415 for unsupported request media type; 500 for an unexpected server failure.

### DELETE /api/offering/registrations/{learnerId}

Path parameter is a positive 64-bit integer. No request body or Content-Type header. With learners 1 and 2 enrolled and 3 first in line, DELETE /api/offering/registrations/1 returns 200:

```json
{"learnerId":1,"promotedLearnerId":3}
```

When nobody qualifies, the same successful drop returns `{"learnerId":1,"promotedLearnerId":null}`. 400 for malformed or nonpositive ID; 404 for unknown learner; 409 for a known learner with no enrolled seat (including a repeated drop or a waitlisted learner), or concurrent lock conflict; 500 for an unexpected failure. A delayed retry after a learner has enrolled again targets the new active seat; the contract has no registration generation token.

### Error representation

Errors use application/problem+json. The Spring MVC advice preserves standard HTTP statuses for transport failures. Domain errors include the request path and timestamp. Body validation adds a fieldErrors object. Representative validation response:

```json
{"type":"about:blank","title":"Bad Request","status":400,"detail":"Request validation failed.","instance":"/api/offering/registrations","timestamp":"2026-12-05T10:00:00Z","fieldErrors":{"learnerId":"must be greater than 0"}}
```

## 5. Review and tradeoffs

| Acceptance check | Observable result |
|---|---|
| Available seat / full course | First two unique eligible learners enroll; third waits. |
| Retry / prerequisite failure | Repeat preserves row and position; failed first admission leaves no row. |
| FIFO / revoked head | Eligible head takes the seat; revoked heads are removed and later entries retain order. |
| Invalid / repeated drop | Error response, equal before/after state. |
| Racing writers | At most capacity enrolled; one row per learner; two drops cannot promote twice for the same seat. |

The implementation loads the queue on drop, O(W) time and memory, appropriate for a bounded interview fixture. A large queue would need indexed paging under the same ordering contract. SQL constraints enforce row-local integrity. Capacity depends on the service lock protocol, so direct registration writes through the console can bypass it. Restart loses the entire roster. The AI-use record and reproducible verification commands accompany the source archive.
