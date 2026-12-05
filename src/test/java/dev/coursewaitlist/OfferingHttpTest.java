package dev.coursewaitlist;

import java.net.URI;
import java.net.http.*;
import java.sql.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OfferingHttpTest {
    private ConfigurableApplicationContext app;
    private DataSource database;
    private HttpClient client;
    private String endpoint;
    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeAll
    void start() {
        app = SpringApplication.run(CourseWaitlistApplication.class, "--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:course_http_test");
        database = app.getBean(DataSource.class);
        client = HttpClient.newHttpClient();
        endpoint = "http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port")
                + "/api/offering/registrations";
    }

    @BeforeEach
    void resetFixture() throws SQLException {
        execute("delete from registration");
        execute("update learner set prerequisite_met = true where id between 1 and 4");
    }

    @AfterAll
    void stop() {
        if (client != null) client.close();
        if (app != null) app.close();
    }

    record Reply(int status, JsonNode body) {}

    Reply send(String method, String suffix, String payload) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(endpoint + suffix))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .method(method, payload == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(payload)).build();
        var result = client.send(request, HttpResponse.BodyHandlers.ofString());
        return new Reply(result.statusCode(), json.readTree(result.body()));
    }

    Reply enroll(int learnerId) throws Exception {
        return send("POST", "", "{\"learnerId\":" + learnerId + "}");
    }

    Reply drop(int learnerId) throws Exception {
        return send("DELETE", "/" + learnerId, null);
    }

    void execute(String sql) throws SQLException {
        try (var c = database.getConnection(); var s = c.createStatement()) {
            s.executeUpdate(sql);
        }
    }

    List<Integer> roster(String status) throws SQLException {
        try (var c = database.getConnection(); var q = c.prepareStatement(
                "select learner_id from registration where status = ? order by id")) {
            q.setString(1, status);
            try (var r = q.executeQuery()) {
                var ids = new ArrayList<Integer>();
                while (r.next()) ids.add(r.getInt(1));
                return ids;
            }
        }
    }

    void fillAndQueue() throws Exception {
        for (int i = 1; i <= 4; i++) {
            var reply = enroll(i);
            assertEquals(201, reply.status());
            assertEquals(i <= 2 ? "ENROLLED" : "WAITLISTED", reply.body().get("status").asString());
        }
    }

    @Test
    void replayPreservesFifoAndRepeatedDropLeavesStateIntact() throws Exception {
        fillAndQueue();
        assertFalse(enroll(3).body().get("created").asBoolean());
        assertEquals(200, enroll(1).status());
        assertEquals(409, drop(3).status());
        assertEquals(List.of(3, 4), roster("WAITLISTED"));
        var result = drop(1);
        assertEquals(200, result.status());
        assertEquals(3, result.body().get("promotedLearnerId").asInt());
        assertEquals(409, drop(1).status());
        assertEquals(List.of(2, 3), roster("ENROLLED"));
        assertEquals(List.of(4), roster("WAITLISTED"));
        assertEquals(201, enroll(1).status());
        assertEquals(List.of(4, 1), roster("WAITLISTED"));
    }

    @Test
    void revokedHeadIsRemovedAndCanReapplyAtTail() throws Exception {
        fillAndQueue();
        execute("update learner set prerequisite_met = false where id = 3");
        assertEquals(4, drop(1).body().get("promotedLearnerId").asInt());
        assertEquals(List.of(2, 4), roster("ENROLLED"));
        assertTrue(roster("WAITLISTED").isEmpty());
        assertEquals(409, enroll(3).status());
        execute("update learner set prerequisite_met = true where id = 3");
        assertEquals(201, enroll(3).status());
        assertEquals(List.of(3), roster("WAITLISTED"));
    }

    @Test
    void noEligibleCandidateLeavesAFreeSeat() throws Exception {
        fillAndQueue();
        execute("update learner set prerequisite_met = false where id in (3,4)");
        assertTrue(drop(1).body().get("promotedLearnerId").isNull());
        assertEquals(List.of(2), roster("ENROLLED"));
        assertTrue(roster("WAITLISTED").isEmpty());
        assertEquals("ENROLLED", enroll(1).body().get("status").asString());
    }

    @Test
    void invalidRequestsHaveClearErrorsAndNoSideEffects() throws Exception {
        assertEquals(409, enroll(5).status());
        assertEquals(404, enroll(99).status());
        assertEquals(404, drop(99).status());
        assertEquals(400, drop(-1).status());
        assertEquals(400, send("DELETE", "/abc", null).status());
        for (String body : List.of("{}", "{", "{\"learnerId\":null}", "{\"learnerId\":0}", "{\"learnerId\":1.5}")) {
            assertEquals(400, send("POST", "", body).status(), body);
        }
        assertTrue(send("POST", "", "{}").body().get("fieldErrors").has("learnerId"));
        assertTrue(roster("ENROLLED").isEmpty());
        assertTrue(roster("WAITLISTED").isEmpty());
    }

    @Test
    void databaseFailureRollsBackBothDropAndPromotion() throws Exception {
        fillAndQueue();
        execute("alter table registration add constraint fail_promotion check " +
                "(learner_id <> 3 or status <> 'ENROLLED')");
        try {
            assertEquals(500, drop(1).status());
            assertEquals(List.of(1, 2), roster("ENROLLED"));
            assertEquals(List.of(3, 4), roster("WAITLISTED"));
        } finally {
            execute("alter table registration drop constraint fail_promotion");
        }
    }

    List<Reply> race(List<Callable<Reply>> jobs) throws Exception {
        var ready = new CountDownLatch(jobs.size());
        var go = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = new ArrayList<Future<Reply>>();
            for (var job : jobs) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!go.await(10, TimeUnit.SECONDS)) throw new TimeoutException("Start gate");
                    return job.call();
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            var replies = new ArrayList<Reply>();
            for (var future : futures) replies.add(future.get(30, TimeUnit.SECONDS));
            return replies;
        }
    }

    @Test
    void concurrentEnrollmentAndDropPreserveCapacityAndUniqueness() throws Exception {
        var arrivals = new ArrayList<Callable<Reply>>();
        for (int i = 0; i < 8; i++) {
            int learner = i % 4 + 1;
            arrivals.add(() -> enroll(learner));
        }
        var replies = race(arrivals);
        assertEquals(4L, replies.stream().filter(r -> r.status() == 201).count());
        assertEquals(4L, replies.stream().filter(r -> r.status() == 200).count());
        var enrolled = roster("ENROLLED");
        var waiting = roster("WAITLISTED");
        assertEquals(2, enrolled.size());
        assertEquals(2, waiting.size());
        var unique = new HashSet<>(enrolled);
        unique.addAll(waiting);
        assertEquals(4, unique.size());
        int leaving = enrolled.getFirst();
        var drops = race(List.of(() -> drop(leaving), () -> drop(leaving)));
        assertEquals(List.of(200, 409), drops.stream().map(Reply::status).sorted().toList());
        assertEquals(List.of(enrolled.getLast(), waiting.getFirst()), roster("ENROLLED"));
        assertEquals(List.of(waiting.getLast()), roster("WAITLISTED"));
    }
}
