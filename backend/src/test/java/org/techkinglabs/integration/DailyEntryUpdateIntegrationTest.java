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
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A real PUT /api/entries/{id} through controller, mapper, service and
 * database. Regression test for the bug where update inserted a new row
 * instead of updating the existing one: unit tests mocked the service,
 * so the seam where the id was dropped was never exercised.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DailyEntryUpdateIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17");

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Test
    void putUpdatesExistingEntryInsteadOfCreatingNewOne() throws Exception {
        long goalId = createGoal();
        String today = LocalDate.now().toString();

        HttpResponse<String> created = send("POST", "/api/entries", """
                {"goalId": %d, "entryDate": "%s", "actualValue": 100, "note": "before"}
                """.formatted(goalId, today));
        assertThat(created.statusCode()).isEqualTo(201);
        long entryId = extractId(created.body());

        HttpResponse<String> updated = send("PUT", "/api/entries/" + entryId, """
                {"goalId": %d, "entryDate": "%s", "actualValue": 250, "note": "after"}
                """.formatted(goalId, today));
        assertThat(updated.statusCode()).isEqualTo(200);
        assertThat(extractId(updated.body())).isEqualTo(entryId);
        assertThat(updated.body()).contains("\"actualValue\":250");
        assertThat(updated.body()).contains("\"note\":\"after\"");

        // Still exactly one entry for the goal, with the new value.
        HttpResponse<String> page = send("GET", "/api/entries?goalId=" + goalId, null);
        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).contains("\"totalElements\":1");
        assertThat(page.body()).contains("\"actualValue\":250");
        assertThat(page.body()).doesNotContain("\"actualValue\":100");
    }

    @Test
    void putOfMissingEntryReturns404() throws Exception {
        long goalId = createGoal();
        String today = LocalDate.now().toString();

        HttpResponse<String> response = send("PUT", "/api/entries/999999", """
                {"goalId": %d, "entryDate": "%s", "actualValue": 10}
                """.formatted(goalId, today));

        assertThat(response.statusCode()).isEqualTo(404);
    }

    private long createGoal() throws Exception {
        HttpResponse<String> response = send("POST", "/api/goals", """
                {"name": "PUT test", "unit": "steps", "active": true,
                 "initialTargetValue": 7000, "initialPeriod": "WEEK"}
                """);
        assertThat(response.statusCode()).isEqualTo(201);
        return extractId(response.body());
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
            builder.GET();
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(json));
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
