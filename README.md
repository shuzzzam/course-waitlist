# CourseWaitlist

A local Spring Boot service for one offering. Two eligible learners can hold seats. Further eligible learners join a FIFO queue. Dropping a seat promotes the earliest learner who still meets the prerequisite. Open **DESIGN.md** for the interview walkthrough and Mermaid diagrams. **AI-USE.md** records AI contributions, review decisions and verification evidence.

## Run

Install a JDK 25 and Maven 3.6.3 or later. The first build needs Maven Central or a populated mirror. Extract the ZIP, open a terminal in the directory containing pom.xml, and run:

```sh
java -version
mvn -version
mvn clean test
mvn spring-boot:run
```

Stop the application with Ctrl+C. To build and run the executable JAR:

```sh
mvn clean package
java -jar target/course-waitlist-1.0.0.jar
```

Swagger UI is at http://localhost:8080/swagger-ui.html. The OpenAPI JSON is at http://localhost:8080/v3/api-docs. The H2 console is at http://localhost:8080/h2-console. Use JDBC URL `jdbc:h2:mem:testdb`, username `sa`, and an empty password. The server binds to loopback. Restart to restore the original fixture.

| Initial fixture | Value |
|---|---|
| Offering / capacity | 1 / 2 seats |
| Eligible learner IDs | 1, 2, 3, 4 |
| Ineligible learner ID | 5 |
| Initial registration rows | 0 |

## Exercise every business endpoint

Run these commands in Bash, macOS Terminal or Git Bash against a fresh process. Each cURL prints the HTTP status and body.

```bash
base=http://localhost:8080/api/offering/registrations
enroll() {
  curl -sS -i -H 'Content-Type: application/json' \
    --data "{\"learnerId\":$1}" "$base"
  echo
}
enroll 1  # 201 ENROLLED
enroll 2  # 201 ENROLLED
enroll 3  # 201 WAITLISTED
enroll 4  # 201 WAITLISTED
enroll 3  # 200 WAITLISTED, created=false
enroll 5  # 409 prerequisite failure
enroll 9  # 404 unknown learner
enroll 0  # 400 field validation
curl -i -X DELETE "$base/4"  # 409 learner is waiting
curl -i -X DELETE "$base/1"  # 200 promotes learner 3
curl -i -X DELETE "$base/1"  # 409 repeated drop
curl -i -X DELETE "$base/2"  # 200 promotes learner 4
curl -i -X DELETE "$base/3"  # 200 promotedLearnerId=null
```

To reproduce revocation, restart and enroll learners 1 through 4 in order. Between requests run `UPDATE learner SET prerequisite_met = FALSE WHERE id = 3;` in the H2 console. Dropping learner 1 now promotes learner 4 and deletes learner 3’s waiting row. Inspect the roster using `SELECT learner_id, status FROM registration ORDER BY id;`.

## Verification

| Command | Coverage |
|---|---|
| `mvn test` | All JUnit 5 / Mockito and real HTTP/H2 tests. |
| `mvn -Dtest=DefaultRegistrationServiceTest test` | Core service decisions, both retry states, invalid requests and promotion side effects. |
| `mvn -Dtest=OfferingHttpTest test` | Random-port server, seeded H2, queue order, malformed inputs, DB rollback and gated concurrent requests. |
| JDK-only commands below | Exhaustive small queues and admission boundary checks against the actual production rule class. |

Run the following from the project root with any shell. The compiler creates the indicated output directory.

```sh
javac --release 25 -d target/rule-check src/main/java/dev/coursewaitlist/entity/RegistrationStatus.java src/main/java/dev/coursewaitlist/exception/RegistrationFailure.java src/main/java/dev/coursewaitlist/service/EnrollmentRules.java verification/RuleCheck.java
java -cp target/rule-check RuleCheck
```

Observed output: `PASS: 1120 admission cases; 8191 ordered queue cases.` The full Maven suite could not start in the authoring environment because the Boot parent POM was absent and Maven Central DNS resolution failed. Full-stack execution and packaging await verification in a dependency-enabled environment.

## Runtime choices and limits

Spring Boot 4.2.0, Java release 25, springdoc 3.2.1 and JUnit Jupiter 5.12.2 are pinned in the POM. The JUnit BOM override keeps the requested Jupiter 5 generation; the HTTP suite starts the application directly and uses the JDK HTTP client. H2, Spring Data, validation, Hibernate and Mockito versions follow Boot dependency management.

The offering row serializes writes. Queue scanning on a drop takes O(W) memory and time. Only service-mediated writes preserve capacity. Console edits are for local demonstrations between commands. In-memory state, local diagnostics, and assumed learner identity limit this build to its assessment setting. A durable deployment or concurrent prerequisite writer would need separate design work.

[Spring Boot system requirements](https://docs.spring.io/spring-boot/system-requirements.html) · [H2 console configuration](https://docs.spring.io/spring-boot/reference/data/sql.html) · [springdoc compatibility](https://springdoc.org/)

## Project directory tree

See the complete source tree below. Generated build output is excluded.

```text
course-waitlist/
├── src
│   ├── main
│   │   ├── java
│   │   │   └── dev
│   │   │       └── coursewaitlist
│   │   │           ├── config
│   │   │           │   └── OpenApiConfig.java
│   │   │           ├── controller
│   │   │           │   └── RegistrationController.java
│   │   │           ├── dto
│   │   │           │   ├── DropResponse.java
│   │   │           │   ├── EnrollmentRequest.java
│   │   │           │   └── EnrollmentResponse.java
│   │   │           ├── entity
│   │   │           │   ├── Learner.java
│   │   │           │   ├── Offering.java
│   │   │           │   ├── Registration.java
│   │   │           │   └── RegistrationStatus.java
│   │   │           ├── exception
│   │   │           │   ├── ApiErrors.java
│   │   │           │   └── RegistrationFailure.java
│   │   │           ├── mapper
│   │   │           │   └── RegistrationMapper.java
│   │   │           ├── repository
│   │   │           │   ├── LearnerRepository.java
│   │   │           │   ├── OfferingRepository.java
│   │   │           │   └── RegistrationRepository.java
│   │   │           ├── service
│   │   │           │   ├── impl
│   │   │           │   │   └── DefaultRegistrationService.java
│   │   │           │   ├── EnrollmentRules.java
│   │   │           │   └── RegistrationService.java
│   │   │           └── CourseWaitlistApplication.java
│   │   └── resources
│   │       ├── application.yml
│   │       ├── data.sql
│   │       └── schema.sql
│   └── test
│       └── java
│           └── dev
│               └── coursewaitlist
│                   ├── DefaultRegistrationServiceTest.java
│                   └── OfferingHttpTest.java
├── verification
│   └── RuleCheck.java
├── AI-USE.md
├── DESIGN.md
├── pom.xml
└── README.md
```
