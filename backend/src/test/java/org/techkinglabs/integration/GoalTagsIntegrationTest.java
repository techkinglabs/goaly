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
 * Goal tags end to end: a goal carries several tags at once, names are
 * unique case-insensitively, a null tagIds update leaves tags alone
 * while an empty list clears them, unknown tag ids are rejected,
 * deleting a tag keeps its goals, and deleting a goal cleans the join
 * rows. Also exercises the V8 migration against real PostgreSQL.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GoalTagsIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17");

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Test
    void goalCarriesMultipleTags() throws Exception {
        long healthId = createTag("Health", "#22c55e");
        long outdoorId = createTag("Outdoor", "#3b82f6");

        // Duplicate name, different case: rejected.
        HttpResponse<String> duplicate = send("POST", "/api/tags",
                "{\"name\": \"health\", \"color\": \"#ef4444\"}");
        assertThat(duplicate.statusCode()).isEqualTo(400);

        // Bad colour: rejected by validation.
        HttpResponse<String> badColor = send("POST", "/api/tags",
                "{\"name\": \"Work\", \"color\": \"green\"}");
        assertThat(badColor.statusCode()).isEqualTo(400);

        // Create a goal with both tags (one id duplicated on purpose).
        HttpResponse<String> created = send("POST", "/api/goals", """
                {"name": "Walking", "unit": "steps", "active": true,
                 "initialTargetValue": 49000, "initialPeriod": "WEEK",
                 "tagIds": [%d, %d, %d]}
                """.formatted(healthId, outdoorId, healthId));
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body()).contains("\"name\":\"Health\"");
        assertThat(created.body()).contains("\"name\":\"Outdoor\"");
        long goalId = extractId(created.body());

        // Unknown tag id on create: rejected, no goal left behind.
        HttpResponse<String> unknown = send("POST", "/api/goals", """
                {"name": "Ghost", "unit": "steps",
                 "initialTargetValue": 1, "initialPeriod": "WEEK",
                 "tagIds": [999999]}
                """);
        assertThat(unknown.statusCode()).isEqualTo(400);
        assertThat(send("GET", "/api/goals?active=false", null).body())
                .doesNotContain("Ghost");

        // Update without tagIds (null): tags unchanged.
        HttpResponse<String> renamed = send("PUT", "/api/goals/" + goalId, """
                {"name": "Walking daily", "unit": "steps", "active": true}
                """);
        assertThat(renamed.statusCode()).isEqualTo(200);
        assertThat(renamed.body()).contains("\"name\":\"Health\"");
        assertThat(renamed.body()).contains("\"name\":\"Outdoor\"");

        // Update with one tag: the set is replaced whole.
        HttpResponse<String> replaced = send("PUT", "/api/goals/" + goalId, """
                {"name": "Walking daily", "unit": "steps", "active": true,
                 "tagIds": [%d]}
                """.formatted(outdoorId));
        assertThat(replaced.body()).contains("\"name\":\"Outdoor\"");
        assertThat(replaced.body()).doesNotContain("\"name\":\"Health\"");

        // Rename/recolor a tag; the goal sees the new label.
        HttpResponse<String> retagged = send("PUT", "/api/tags/" + outdoorId,
                "{\"name\": \"Outside\", \"color\": \"#f59e0b\"}");
        assertThat(retagged.statusCode()).isEqualTo(200);
        assertThat(send("GET", "/api/goals/" + goalId, null).body())
                .contains("\"name\":\"Outside\"");

        // Empty tagIds clears all tags.
        HttpResponse<String> cleared = send("PUT", "/api/goals/" + goalId, """
                {"name": "Walking daily", "unit": "steps", "active": true,
                 "tagIds": []}
                """);
        assertThat(cleared.body()).contains("\"tags\":[]");

        // Reassign, then delete the tag: goal survives, tag is gone.
        send("PUT", "/api/goals/" + goalId, """
                {"name": "Walking daily", "unit": "steps", "active": true,
                 "tagIds": [%d]}
                """.formatted(healthId));
        assertThat(send("DELETE", "/api/tags/" + healthId, null).statusCode()).isEqualTo(204);
        HttpResponse<String> afterTagDelete = send("GET", "/api/goals/" + goalId, null);
        assertThat(afterTagDelete.statusCode()).isEqualTo(200);
        assertThat(afterTagDelete.body()).contains("\"tags\":[]");

        // Deleting the goal cleans its join rows without FK errors;
        // the remaining tag is untouched.
        send("PUT", "/api/goals/" + goalId, """
                {"name": "Walking daily", "unit": "steps", "active": true,
                 "tagIds": [%d]}
                """.formatted(outdoorId));
        assertThat(send("DELETE", "/api/goals/" + goalId, null).statusCode()).isEqualTo(204);
        assertThat(send("GET", "/api/tags", null).body()).contains("\"name\":\"Outside\"");
    }

    private long createTag(String name, String color) throws Exception {
        HttpResponse<String> response = send("POST", "/api/tags",
                "{\"name\": \"%s\", \"color\": \"%s\"}".formatted(name, color));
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
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(json));
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
