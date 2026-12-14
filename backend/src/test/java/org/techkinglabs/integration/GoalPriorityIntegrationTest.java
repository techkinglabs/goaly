package org.techkinglabs.integration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Goal priority end to end against real PostgreSQL (exercises the V9
 * migration): create without priority defaults to MEDIUM, an explicit
 * value is stored, an update without priority preserves the stored
 * value (an old client must not reset it), an explicit update
 * replaces it, and an unknown value is a 400 that changes nothing.
 * Rows written before V9 get MEDIUM from the migration's column
 * default; that path is not covered here because Testcontainers
 * starts from an empty database and Flyway applies V1..V9 at once.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GoalPriorityIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17");

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Test
    void priorityDefaultsPreservesAndReplaces() throws Exception {
        // Create without priority: MEDIUM.
        HttpResponse<String> defaulted = send("POST", "/api/goals", """
                {"name": "Walking", "unit": "steps", "active": true,
                 "initialTargetValue": 49000, "initialPeriod": "WEEK"}
                """);
        assertThat(defaulted.statusCode()).isEqualTo(201);
        assertThat(defaulted.body()).contains("\"priority\":\"MEDIUM\"");

        // Create with explicit HIGH.
        HttpResponse<String> created = send("POST", "/api/goals", """
                {"name": "Sleep", "unit": "hours", "active": true,
                 "initialTargetValue": 7, "initialPeriod": "DAY",
                 "priority": "HIGH"}
                """);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body()).contains("\"priority\":\"HIGH\"");
        long goalId = extractId(created.body());

        // Update without priority (old client): HIGH survives.
        HttpResponse<String> renamed = send("PUT", "/api/goals/" + goalId, """
                {"name": "Sleep at 23:00", "unit": "hours", "active": true}
                """);
        assertThat(renamed.statusCode()).isEqualTo(200);
        assertThat(renamed.body()).contains("\"priority\":\"HIGH\"");

        // Explicit null behaves the same as absent.
        HttpResponse<String> nulled = send("PUT", "/api/goals/" + goalId, """
                {"name": "Sleep at 23:00", "unit": "hours", "active": true,
                 "priority": null}
                """);
        assertThat(nulled.statusCode()).isEqualTo(200);
        assertThat(nulled.body()).contains("\"priority\":\"HIGH\"");

        // Explicit value replaces it.
        HttpResponse<String> lowered = send("PUT", "/api/goals/" + goalId, """
                {"name": "Sleep at 23:00", "unit": "hours", "active": true,
                 "priority": "LOW"}
                """);
        assertThat(lowered.statusCode()).isEqualTo(200);
        assertThat(lowered.body()).contains("\"priority\":\"LOW\"");

        // Unknown value: 400, stored value untouched.
        HttpResponse<String> invalid = send("PUT", "/api/goals/" + goalId, """
                {"name": "Sleep at 23:00", "unit": "hours", "active": true,
                 "priority": "URGENT"}
                """);
        assertThat(invalid.statusCode()).isEqualTo(400);
        assertThat(send("GET", "/api/goals/" + goalId, null).body())
                .contains("\"priority\":\"LOW\"");
    }

    private long extractId(String json) {
        Matcher matcher = Pattern.compile("\"id\"\\s*:\\s*(\\d+)").matcher(json);
        assertThat(matcher.find()).as("id in %s", json).isTrue();
        return Long.parseLong(matcher.group(1));
    }

    private HttpResponse<String> send(String method, String path, String json) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path));
        if (json == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(json));
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
