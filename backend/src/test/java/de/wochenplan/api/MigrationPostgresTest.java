package de.wochenplan.api;

import com.fasterxml.jackson.databind.JsonNode;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** Migrates genuine populated V1 data in an isolated schema before starting the new API. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "POSTGRES_TEST_URL", matches = ".+")
class MigrationPostgresTest {
    private static final String SCHEMA = "migration_" + UUID.randomUUID().toString().replace("-", "");
    @Autowired TestRestTemplate http;

    private static Connection connection() throws SQLException {
        return DriverManager.getConnection(System.getenv("POSTGRES_TEST_URL"),
                System.getenv("POSTGRES_TEST_USER"), System.getenv("POSTGRES_TEST_PASSWORD"));
    }

    private static Flyway flyway(String schema, String target) {
        var config = Flyway.configure().dataSource(System.getenv("POSTGRES_TEST_URL"),
                        System.getenv("POSTGRES_TEST_USER"), System.getenv("POSTGRES_TEST_PASSWORD"))
                .schemas(schema).defaultSchema(schema);
        if (target != null) config.target(target);
        return config.load();
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws Exception {
        flyway(SCHEMA, "1").migrate();
        try (var c = connection(); var s = c.createStatement()) {
            c.setSchema(SCHEMA);
            s.executeUpdate("insert into recipes(id,version,name,portions,vegetarian,instructions) values "
                    + "('legacy-false',7,'Alt','4.00',false,'Kochen'),('legacy-true',4,'Alt2','2',true,'Kochen')");
            s.executeUpdate("insert into recipe_ingredients values "
                    + "('legacy-false',0,'Tomaten','400.000','g'),('legacy-true',0,'Bohnen','0.499','kg')");
            s.executeUpdate("insert into week_plans values ('old-plan',9,'2026-12-26')");
            for (int n = 0; n < 7; n++)
                s.executeUpdate("insert into plan_entries values ('old-plan'," + n + ",'"
                        + (n < 5 ? "legacy-false" : "legacy-true") + "')");
        }
        registry.add("spring.datasource.url", () -> System.getenv("POSTGRES_TEST_URL")
                + (System.getenv("POSTGRES_TEST_URL").contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA);
        registry.add("spring.datasource.username", () -> System.getenv("POSTGRES_TEST_USER"));
        registry.add("spring.datasource.password", () -> System.getenv("POSTGRES_TEST_PASSWORD"));
        registry.add("spring.flyway.default-schema", () -> SCHEMA);
    }

    @AfterAll static void cleanup() throws Exception {
        try (var c = connection(); var s = c.createStatement()) {
            s.execute("drop schema if exists " + SCHEMA + " cascade");
        }
    }

    @Test void upgradesLegacyRowsAndApiCanReadEditAndPlanFalseRecipe() throws Exception {
        try (var c = connection(); var s = c.createStatement()) {
            c.setSchema(SCHEMA);
            try (var rows = s.executeQuery("select id,version,vegetarian,portions from recipes order by id")) {
                assertTrue(rows.next()); assertEquals("legacy-false", rows.getString(1));
                assertEquals(7, rows.getLong(2)); assertFalse(rows.getBoolean(3)); assertEquals("4.00", rows.getString(4));
                assertTrue(rows.next()); assertEquals("legacy-true", rows.getString(1));
                assertEquals(4, rows.getLong(2)); assertTrue(rows.getBoolean(3)); assertFalse(rows.next());
            }
            try (var rows = s.executeQuery("select count(*),min(person_count),max(person_count) from plan_entries")) {
                assertTrue(rows.next()); assertEquals(7, rows.getInt(1)); assertEquals(3, rows.getInt(2)); assertEquals(3, rows.getInt(3));
            }
            try (var rows = s.executeQuery("select version from week_plans where id='old-plan'")) {
                assertTrue(rows.next()); assertEquals(9, rows.getLong(1));
            }
            try (var rows = s.executeQuery("select amount from recipe_ingredients where recipe_id='legacy-false'")) {
                assertTrue(rows.next()); assertEquals("400.000", rows.getString(1));
            }
            assertEquals("23502", assertThrows(SQLException.class, () -> s.executeUpdate(
                    "insert into plan_entries(plan_id,day_offset,recipe_id) values ('old-plan',0,'legacy-false')")).getSQLState());
            assertEquals("23502", assertThrows(SQLException.class, () -> s.executeUpdate(
                    "update plan_entries set person_count=null where plan_id='old-plan'")).getSQLState());
            assertEquals("23514", assertThrows(SQLException.class, () -> s.executeUpdate(
                    "update plan_entries set person_count=0 where plan_id='old-plan'")).getSQLState());
            assertEquals("23514", assertThrows(SQLException.class, () -> s.executeUpdate(
                    "update plan_entries set person_count=-1 where plan_id='old-plan'")).getSQLState());
        }
        var old = http.getForObject("/api/recipes/legacy-false", JsonNode.class);
        assertFalse(old.has("vegetarian"));
        assertEquals("400.000", old.path("ingredients").get(0).path("amount").asText());
        var plan = http.getForObject("/api/plans/old-plan", JsonNode.class);
        assertEquals(9, plan.path("version").asLong());
        assertEquals(3, plan.path("days").get(0).path("personCount").asInt());
        assertEquals("300", plan.path("days").get(0).path("ingredients").get(0).path("amount").asText());
        var edited = Map.of("name", "Bearbeitet", "portions", "4", "instructions", "Neu",
                "vegetarian", false, "version", 7,
                "ingredients", List.of(Map.of("name", "Tomaten", "amount", "800", "unit", "g")));
        assertEquals(200, http.exchange("/api/recipes/legacy-false", HttpMethod.PUT,
                new HttpEntity<>(edited), JsonNode.class).getStatusCode().value());
        assertEquals("600", http.getForObject("/api/plans/old-plan", JsonNode.class)
                .path("days").get(0).path("ingredients").get(0).path("amount").asText());
        var entries = IntStream.range(0, 7).mapToObj(i ->
                Map.of("offset", i, "recipeId", "legacy-false", "personCount", i + 1)).toList();
        assertEquals(200, http.postForEntity("/api/plans", Map.of("startDate", "2026-12-26",
                "entries", entries), JsonNode.class).getStatusCode().value());
        var newRecipe = http.postForEntity("/api/recipes", Map.of("name", "Neu", "portions", "1",
                "instructions", "Kochen", "vegetarian", false,
                "ingredients", List.of(Map.of("name", "A", "amount", "0.499", "unit", "g"))), JsonNode.class);
        assertEquals(200, newRecipe.getStatusCode().value());
        assertFalse(newRecipe.getBody().has("vegetarian"));
        try (var c = connection(); var s = c.createStatement()) {
            c.setSchema(SCHEMA);
            try (var rows = s.executeQuery("select vegetarian from recipes where id='legacy-false'")) {
                assertTrue(rows.next()); assertFalse(rows.getBoolean(1));
            }
            try (var query = c.prepareStatement("select vegetarian from recipes where id=?")) {
                query.setString(1, newRecipe.getBody().path("id").asText());
                try (var rows = query.executeQuery()) {
                    assertTrue(rows.next()); assertTrue(rows.getBoolean(1));
                }
            }
        }
        assertEquals(0, flyway(SCHEMA, null).migrate().migrationsExecuted);
    }

    @Test void freshSchemaMigratesAndRepeatedStartupIsIdempotent() throws Exception {
        String schema = "fresh_" + UUID.randomUUID().toString().replace("-", "");
        try {
            assertEquals(2, flyway(schema, null).migrate().migrationsExecuted);
            assertEquals(0, flyway(schema, null).migrate().migrationsExecuted);
        } finally {
            try (var c = connection(); var s = c.createStatement()) {
                s.execute("drop schema if exists " + schema + " cascade");
            }
        }
    }
}
