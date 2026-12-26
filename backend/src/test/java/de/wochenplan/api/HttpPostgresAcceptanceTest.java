package de.wochenplan.api;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** HTTP-to-PostgreSQL check; the URL must explicitly designate a disposable test database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "POSTGRES_TEST_URL", matches = ".+")
class HttpPostgresAcceptanceTest {
    @Autowired TestRestTemplate http;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("POSTGRES_TEST_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("POSTGRES_TEST_USER"));
        registry.add("spring.datasource.password", () -> System.getenv("POSTGRES_TEST_PASSWORD"));
    }

    private Map<String, Object> recipe(String name, String portions, String amount, String unit) {
        return Map.of("name", name, "portions", portions, "vegetarian", true,
                "instructions", "Zubereiten", "ingredients",
                List.of(Map.of("name", "Tomaten", "amount", amount, "unit", unit)));
    }

    @Test
    void recipePlanRereadUpdateValidationAndImportFailuresOverHttp() {
        var aResponse = http.postForEntity("/api/recipes", recipe("A", "4", "400", "g"), JsonNode.class);
        var bResponse = http.postForEntity("/api/recipes", recipe("B", "3", "1", "kg"), JsonNode.class);
        assertEquals(200, aResponse.getStatusCode().value());
        assertEquals(200, bResponse.getStatusCode().value());
        JsonNode a = aResponse.getBody(), b = bResponse.getBody();
        assertNotNull(a);
        assertNotNull(b);
        assertFalse(a.has("vegetarian"));
        String aId = a.path("id").asText(), bId = b.path("id").asText();
        var entries = IntStream.range(0, 7).mapToObj(i ->
                Map.of("offset", i, "recipeId", i < 2 ? aId : bId, "personCount", i == 1 ? 2 : 3)).toList();
        var created = http.postForEntity("/api/plans",
                Map.of("startDate", "2026-12-26", "entries", entries), JsonNode.class);
        assertEquals(200, created.getStatusCode().value());
        JsonNode plan = created.getBody();
        assertNotNull(plan);
        assertEquals(7, plan.path("days").size());
        assertEquals("2027-01-01", plan.path("days").get(6).path("date").asText());
        assertEquals("300", plan.path("days").get(0).path("ingredients").get(0).path("amount").asText());
        assertEquals(2, plan.path("days").get(1).path("personCount").asInt());
        assertEquals("200", plan.path("days").get(1).path("ingredients").get(0).path("amount").asText());
        assertEquals("500", plan.path("shoppingList").get(0).path("amount").asText());
        assertEquals("g", plan.path("shoppingList").get(0).path("unit").asText());
        assertEquals("5", plan.path("shoppingList").get(1).path("amount").asText());
        assertEquals("kg", plan.path("shoppingList").get(1).path("unit").asText());

        String planId = plan.path("id").asText();
        var reversed = IntStream.range(0, 7).mapToObj(i ->
                new java.util.HashMap<String, Object>(Map.of("offset", 6 - i, "recipeId", aId,
                        "personCount", 3))).toList();
        reversed.get(1).put("personCount", 3.0);
        var invalidPlan = http.exchange("/api/plans/" + planId, HttpMethod.PUT,
                new HttpEntity<>(Map.of("startDate", "2026-12-27", "version", plan.path("version").asLong(),
                        "entries", reversed)), JsonNode.class);
        assertEquals(400, invalidPlan.getStatusCode().value());
        assertTrue(invalidPlan.getBody().path("fields").has("entries[1].personCount"));
        assertEquals(plan, http.getForObject("/api/plans/" + planId, JsonNode.class));
        reversed.get(1).put("personCount", 3);
        reversed.get(1).put("recipeId", "missing");
        var missing = http.exchange("/api/plans/" + planId, HttpMethod.PUT,
                new HttpEntity<>(Map.of("startDate", "2026-12-27", "version", plan.path("version").asLong(),
                        "entries", reversed)), JsonNode.class);
        assertEquals(400, missing.getStatusCode().value());
        assertEquals(plan, http.getForObject("/api/plans/" + planId, JsonNode.class));
        reversed.get(1).put("recipeId", aId);
        var stale = http.exchange("/api/plans/" + planId, HttpMethod.PUT,
                new HttpEntity<>(Map.of("startDate", "2026-12-27", "version", 999,
                        "entries", reversed)), JsonNode.class);
        assertEquals(409, stale.getStatusCode().value());
        assertEquals(plan, http.getForObject("/api/plans/" + planId, JsonNode.class));
        reversed.get(1).remove("personCount");
        var oldClient = http.postForEntity("/api/plans", Map.of("startDate", "2026-12-26",
                "entries", reversed), JsonNode.class);
        assertEquals(400, oldClient.getStatusCode().value());
        assertTrue(oldClient.getBody().path("fields").has("entries[1].personCount"));

        var update = new java.util.HashMap<>(recipe("A geändert", "4", "800", "g"));
        update.put("version", a.path("version").asLong());
        var updated = http.exchange("/api/recipes/" + aId, HttpMethod.PUT, new HttpEntity<>(update), JsonNode.class);
        assertEquals(200, updated.getStatusCode().value());
        var read = http.getForEntity("/api/plans/" + plan.path("id").asText(), JsonNode.class);
        assertEquals(200, read.getStatusCode().value());
        assertEquals("A geändert", read.getBody().path("days").get(0).path("recipeName").asText());
        assertEquals("1000", read.getBody().path("shoppingList").get(0).path("amount").asText());

        update.put("version", updated.getBody().path("version").asLong());
        update.put("name", "");
        var invalid = http.exchange("/api/recipes/" + aId, HttpMethod.PUT, new HttpEntity<>(update), JsonNode.class);
        assertEquals(400, invalid.getStatusCode().value());
        assertTrue(invalid.getBody().path("fields").has("name"));
        assertEquals("A geändert", http.getForObject("/api/recipes/" + aId, JsonNode.class).path("name").asText());

        reversed.get(1).put("personCount", Integer.MAX_VALUE);
        reversed.get(2).put("personCount", 1);
        var saved = http.exchange("/api/plans/" + planId, HttpMethod.PUT,
                new HttpEntity<>(Map.of("startDate", "2026-12-27", "version", plan.path("version").asLong(),
                        "entries", reversed)), JsonNode.class);
        assertEquals(200, saved.getStatusCode().value());
        assertEquals(Integer.MAX_VALUE, saved.getBody().path("days").get(5).path("personCount").asInt());
        assertEquals(1, saved.getBody().path("days").get(4).path("personCount").asInt());
        assertEquals(saved.getBody(), http.getForObject("/api/plans/" + planId, JsonNode.class));

        var legacyRequest = http.postForEntity("/api/imports/preview",
                Map.of("url", "http://127.0.0.1/", "rightsConfirmed", false), JsonNode.class);
        assertEquals(400, legacyRequest.getStatusCode().value());
        assertEquals("URL", legacyRequest.getBody().path("code").asText());
        var privateTarget = http.postForEntity("/api/imports/preview",
                Map.of("url", "http://127.0.0.1/", "rightsConfirmed", true), JsonNode.class);
        assertEquals(400, privateTarget.getStatusCode().value());
        assertEquals("URL", privateTarget.getBody().path("code").asText());
    }
}
