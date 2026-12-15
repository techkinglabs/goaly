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
 * Activity mapping flow end to end: an Ice Skating entry automatically
 * counts toward Physical Activity through a generated, linked entry;
 * updating the source syncs it, the generated entry cannot be edited
 * directly, a coefficient change recalculates it, and deleting the
 * source removes it. Also exercises the V6 migration against real
 * PostgreSQL.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ActivityMappingIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17");

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Test
    void skatingEntryCountsTowardPhysicalActivity() throws Exception {
        long physicalId = createGoal("Physical Activity", "steps", 49000);
        long skatingId = createGoal("Ice Skating", "kcal", 1000);
        String today = LocalDate.now().toString();

        HttpResponse<String> mapping = send("POST", "/api/activity-mappings", """
                {"sourceGoalId": %d, "targetGoalId": %d,
                 "coefficient": 20, "validFrom": "%s", "enabled": true, "description": "walking ~65 kcal/km, so ~20 steps/kcal"}
                """.formatted(skatingId, physicalId, today));
        assertThat(mapping.statusCode()).isEqualTo(201);
        assertThat(mapping.body()).contains("20 steps/kcal");
        long mappingId = extractId(mapping.body());

        // Chaining is rejected: Physical Activity cannot become a source.
        HttpResponse<String> chained = send("POST", "/api/activity-mappings", """
                {"sourceGoalId": %d, "targetGoalId": %d,
                 "coefficient": 1, "validFrom": "%s"}
                """.formatted(physicalId, skatingId, today));
        assertThat(chained.statusCode()).isEqualTo(400);

        // 300 kcal skating -> 6000 steps in Physical Activity.
        HttpResponse<String> created = send("POST", "/api/entries", """
                {"goalId": %d, "entryDate": "%s", "actualValue": 300, "note": "30 min"}
                """.formatted(skatingId, today));
        assertThat(created.statusCode()).isEqualTo(201);
        // No explicit choice under an enabled mapping: counting is
        // persisted on the source entry.
        assertThat(created.body()).contains("\"countTowardTarget\":true");
        long sourceId = extractId(created.body());

        String physicalEntries = entriesOf(physicalId);
        assertThat(physicalEntries).contains("\"totalElements\":1");
        assertThat(physicalEntries).contains("\"generated\":true");
        // The choice lives on the source entry only.
        assertThat(physicalEntries).contains("\"countTowardTarget\":null");
        assertThat(physicalEntries).contains("\"sourceEntryId\":" + sourceId);
        assertThat(physicalEntries).contains("Calculated from Ice Skating (300 kcal) · 30 min");
        long generatedId = extractId(physicalEntries);

        // The generated entry cannot be edited or deleted directly.
        HttpResponse<String> editGenerated = send("PUT", "/api/entries/" + generatedId, """
                {"goalId": %d, "entryDate": "%s", "actualValue": 1}
                """.formatted(physicalId, today));
        assertThat(editGenerated.statusCode()).isEqualTo(400);
        assertThat(send("DELETE", "/api/entries/" + generatedId, null).statusCode()).isEqualTo(400);

        // Updating the source syncs the projection: 350 kcal -> 7000.
        HttpResponse<String> updated = send("PUT", "/api/entries/" + sourceId, """
                {"goalId": %d, "entryDate": "%s", "actualValue": 350, "note": "35 min"}
                """.formatted(skatingId, today));
        assertThat(updated.statusCode()).isEqualTo(200);
        assertThat(entriesOf(physicalId)).contains("Calculated from Ice Skating (350 kcal) · 35 min");

        // Coefficient change recalculates: 350 * 25 = 8750.
        HttpResponse<String> remapped = send("PUT", "/api/activity-mappings/" + mappingId, """
                {"sourceGoalId": %d, "targetGoalId": %d,
                 "coefficient": 25, "validFrom": "%s", "enabled": true}
                """.formatted(skatingId, physicalId, today));
        assertThat(remapped.statusCode()).isEqualTo(200);
        assertThat(remapped.body()).contains("\"generatedCount\":1");
        assertThat(entriesOf(physicalId)).contains("8750");

        // Opting out on update removes the projection.
        HttpResponse<String> optedOut = send("PUT", "/api/entries/" + sourceId, """
                {"goalId": %d, "entryDate": "%s", "actualValue": 350, "note": "35 min",
                 "countTowardTarget": false}
                """.formatted(skatingId, today));
        assertThat(optedOut.statusCode()).isEqualTo(200);
        assertThat(optedOut.body()).contains("\"countTowardTarget\":false");
        assertThat(entriesOf(physicalId)).contains("\"totalElements\":0");

        // Updating the mapping (backfill included) must not resurrect
        // the opted-out entry.
        HttpResponse<String> backfilled = send("PUT", "/api/activity-mappings/" + mappingId, """
                {"sourceGoalId": %d, "targetGoalId": %d,
                 "coefficient": 25, "validFrom": "%s", "enabled": true,
                 "applyToExisting": true}
                """.formatted(skatingId, physicalId, today));
        assertThat(backfilled.statusCode()).isEqualTo(200);
        assertThat(backfilled.body()).contains("\"generatedCount\":0");
        assertThat(entriesOf(physicalId)).contains("\"totalElements\":0");

        // An update without an explicit choice keeps the opt-out.
        HttpResponse<String> keptOptOut = send("PUT", "/api/entries/" + sourceId, """
                {"goalId": %d, "entryDate": "%s", "actualValue": 350, "note": "35 min"}
                """.formatted(skatingId, today));
        assertThat(keptOptOut.statusCode()).isEqualTo(200);
        assertThat(keptOptOut.body()).contains("\"countTowardTarget\":false");
        assertThat(entriesOf(physicalId)).contains("\"totalElements\":0");

        // Opting back in recreates it; deleting the source removes it.
        HttpResponse<String> optedIn = send("PUT", "/api/entries/" + sourceId, """
                {"goalId": %d, "entryDate": "%s", "actualValue": 350, "note": "35 min",
                 "countTowardTarget": true}
                """.formatted(skatingId, today));
        assertThat(optedIn.body()).contains("\"countTowardTarget\":true");
        assertThat(entriesOf(physicalId)).contains("\"totalElements\":1");
        assertThat(send("DELETE", "/api/entries/" + sourceId, null).statusCode()).isEqualTo(204);
        assertThat(entriesOf(physicalId)).contains("\"totalElements\":0");

        // Quick-add style entry: opted out at creation. It is
        // stored with the opt-out and a later mapping backfill (or
        // re-enable) still does not count it.
        HttpResponse<String> quickAdd = send("POST", "/api/entries", """
                {"goalId": %d, "entryDate": "%s", "actualValue": 30, "note": "30 min",
                 "countTowardTarget": false}
                """.formatted(skatingId, today));
        assertThat(quickAdd.statusCode()).isEqualTo(201);
        assertThat(quickAdd.body()).contains("\"countTowardTarget\":false");
        assertThat(entriesOf(physicalId)).contains("\"totalElements\":0");
        HttpResponse<String> reEnabled = send("PUT", "/api/activity-mappings/" + mappingId, """
                {"sourceGoalId": %d, "targetGoalId": %d,
                 "coefficient": 25, "validFrom": "%s", "enabled": true,
                 "applyToExisting": true}
                """.formatted(skatingId, physicalId, today));
        assertThat(reEnabled.body()).contains("\"generatedCount\":0");
        assertThat(entriesOf(physicalId)).contains("\"totalElements\":0");

        // Deleting the target goal cleans the mapping without FK errors.
        assertThat(send("DELETE", "/api/goals/" + physicalId, null).statusCode()).isEqualTo(204);
        HttpResponse<String> mappings = send("GET", "/api/activity-mappings", null);
        assertThat(mappings.body()).doesNotContain("\"id\":" + mappingId);
    }

    private long createGoal(String name, String unit, int target) throws Exception {
        HttpResponse<String> response = send("POST", "/api/goals", """
                {"name": "%s", "unit": "%s", "active": true,
                 "initialTargetValue": %d, "initialPeriod": "WEEK"}
                """.formatted(name, unit, target));
        assertThat(response.statusCode()).isEqualTo(201);
        return extractId(response.body());
    }

    private String entriesOf(long goalId) throws Exception {
        HttpResponse<String> response = send("GET", "/api/entries?goalId=" + goalId, null);
        assertThat(response.statusCode()).isEqualTo(200);
        return response.body();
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
