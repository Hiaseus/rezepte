package de.wochenplan.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.wochenplan.api.*;
import de.wochenplan.domain.Recipe;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

/** Real PostgreSQL only: never points at a default/deployment database. */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "POSTGRES_TEST_URL", matches = ".+")
class PersistenceIntegrationTest {
    @Autowired RecipeService recipes;
    @Autowired PlanService plans;
    @Autowired PlatformTransactionManager transactions;
    @PersistenceContext EntityManager em;
    private final ObjectMapper mapper = new ObjectMapper();

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("POSTGRES_TEST_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("POSTGRES_TEST_USER"));
        registry.add("spring.datasource.password", () -> System.getenv("POSTGRES_TEST_PASSWORD"));
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.open-in-view", () -> "false");
        registry.add("spring.flyway.enabled", () -> "true");
    }
    private Input.RecipeData recipe(String name, String amount, boolean vegetarian, Long version) {
        return new Input.RecipeData(name, "4", "Kochen", "", "",
                List.of(new Recipe.Ingredient("Tomaten", amount, "g")), version);
    }
    private Input.PlanData plan(String recipeId, Long version) {
        return new Input.PlanData(LocalDate.of(2026, 12, 26), IntStream.range(0, 7)
                .mapToObj(n -> new de.wochenplan.domain.WeekPlan.Entry(n, recipeId, 3)).toList(), version);
    }
    @Test void persistedPlanRecalculatesAndRejectsStaleChanges() {
        var recipe = recipes.create(recipe("Original", "400", true, null));
        var plan = plans.create(plan(recipe.id(), null));
        assertEquals(7, plan.days().size());
        assertEquals("300", plan.days().getFirst().ingredients().getFirst().amount());
        assertEquals("2100", plan.shoppingList().getFirst().amount());
        var changed = recipes.update(recipe.id(), recipe("Geändert", "800", true, recipe.version()));
        var reread = plans.get(plan.id());
        assertEquals("Geändert", reread.days().getFirst().recipeName());
        assertEquals("4200", reread.shoppingList().getFirst().amount());
        assertThrows(ApiException.class, () -> recipes.update(recipe.id(), recipe("Veraltet", "1", true, recipe.version())));
        var again = recipes.update(recipe.id(), recipe("Erneut", "800", false, changed.version()));
        assertEquals("Erneut", recipes.get(recipe.id()).name());
        assertTrue(again.version() > changed.version());
        var updatedPlan = plans.update(plan.id(), plan(recipe.id(), plan.version()));
        assertTrue(updatedPlan.version() > plan.version());
        assertThrows(ApiException.class, () -> plans.update(plan.id(), plan(recipe.id(), plan.version())));
    }
    @Test void ingredientOnlyChangeAdvancesVersion() {
        var first = recipes.create(recipe("Gleich", "400", true, null));
        var second = recipes.update(first.id(), recipe("Gleich", "401", true, first.version()));
        assertTrue(second.version() > first.version());
        assertEquals(second.version(), recipes.get(first.id()).version());
    }
    @Test void invalidRequestCannotReplaceStoredRecipe() throws Exception {
        var first = recipes.create(recipe("Erhalten", "400", true, null));
        var invalid = mapper.readTree("{\"name\":\"\",\"portions\":\"0\",\"ingredients\":[]}");
        assertThrows(ApiException.class, () -> recipes.update(first.id(), new Input().recipe(invalid, true)));
        assertEquals(first, recipes.get(first.id()));
    }
    @Test void failedPlanUpdateRetainsAllOldEntries() {
        var first = recipes.create(recipe("Alt", "400", true, null));
        var plan = plans.create(plan(first.id(), null));
        assertThrows(ApiException.class, () -> plans.update(plan.id(), plan("missing", plan.version())));
        assertEquals(plan, plans.get(plan.id()));
    }
    @Test void assignmentAndRecipeUpdateBothSucceedConcurrently() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int n = 0; n < 5; n++) {
                var first = recipes.create(recipe("Race", "400", true, null));
                CountDownLatch start = new CountDownLatch(1);
                Future<Boolean> assignment = pool.submit(() -> {
                    start.await();
                    try { plans.create(plan(first.id(), null)); return true; }
                    catch (ApiException e) { assertEquals(409, e.status); return false; }
                });
                Future<Boolean> change = pool.submit(() -> {
                    start.await();
                    try { recipes.update(first.id(), recipe("Race", "400", false, first.version())); return true; }
                    catch (ApiException e) { assertEquals(409, e.status); return false; }
                });
                start.countDown();
                assertTrue(assignment.get(15, TimeUnit.SECONDS));
                assertTrue(change.get(15, TimeUnit.SECONDS));
            }
        } finally { pool.shutdownNow(); }
    }
    @Test void repeatableReadKeepsRecipeAndIngredientsInOneSnapshot() throws Exception {
        var first = recipes.create(recipe("Vorher", "400", true, null));
        var savedPlan = plans.create(plan(first.id(), null));
        TransactionTemplate snapshot = new TransactionTemplate(transactions);
        snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshot.setReadOnly(true);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            snapshot.execute(status -> {
                // Start snapshot without initializing the recipe's element collection.
                Recipe old = em.find(Recipe.class, first.id());
                try {
                    pool.submit(() -> recipes.update(first.id(), recipe("Nachher", "800", true, first.version())))
                            .get(15, TimeUnit.SECONDS);
                } catch (Exception e) { throw new AssertionError(e); }
                var view = plans.get(savedPlan.id());
                assertEquals("Vorher", old.name);
                assertEquals("Vorher", view.days().getFirst().recipeName());
                assertEquals("2100", view.shoppingList().getFirst().amount());
                return null;
            });
            assertEquals("4200", plans.get(savedPlan.id()).shoppingList().getFirst().amount());
        } finally { pool.shutdownNow(); }
    }
}
