package de.wochenplan.service;

import de.wochenplan.api.*;
import de.wochenplan.domain.*;
import jakarta.persistence.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LockingTest {
    private Recipe recipe(String id) {
        Recipe r = new Recipe();
        r.id = id; r.name = id; r.portions = "4";
        r.instructions = "Kochen"; r.sourceUrl = ""; r.sourceNote = "";
        r.ingredients.add(new Recipe.Ingredient("Tomaten", "400", "g"));
        return r;
    }
    @Test void planLocksDistinctRecipesInGlobalOrderBeforePersisting() {
        EntityManager em = mock(EntityManager.class);
        PlanService service = new PlanService();
        ReflectionTestUtils.setField(service, "em", em);
        Recipe a = recipe("a"), z = recipe("z");
        when(em.find(Recipe.class, "a", LockModeType.PESSIMISTIC_WRITE)).thenReturn(a);
        when(em.find(Recipe.class, "z", LockModeType.PESSIMISTIC_WRITE)).thenReturn(z);
        when(em.find(Recipe.class, "a")).thenReturn(a);
        when(em.find(Recipe.class, "z")).thenReturn(z);
        var entries = java.util.stream.IntStream.range(0, 7)
                .mapToObj(n -> new WeekPlan.Entry(n, n % 2 == 0 ? "z" : "a", 3)).toList();
        var plan = service.create(new Input.PlanData(LocalDate.of(2026, 12, 26), entries, null));
        var order = inOrder(em);
        order.verify(em).find(Recipe.class, "a", LockModeType.PESSIMISTIC_WRITE);
        order.verify(em).find(Recipe.class, "z", LockModeType.PESSIMISTIC_WRITE);
        order.verify(em).persist(any(WeekPlan.class));
        assertEquals("2100", plan.shoppingList().getFirst().amount());
        assertEquals(7, plan.days().size());
    }
    @Test void assignedRecipeCanBeUpdatedWithoutVegetarianRestriction() {
        EntityManager em = mock(EntityManager.class);
        RecipeService service = new RecipeService();
        ReflectionTestUtils.setField(service, "em", em);
        Recipe old = recipe("r");
        when(em.find(Recipe.class, "r", LockModeType.PESSIMISTIC_WRITE)).thenReturn(old);
        var input = new Input.RecipeData("Änderung", "1", "Neu", "", "",
                List.of(new Recipe.Ingredient("Neu", "1", "kg")), 0L);
        service.update("r", input);
        assertEquals("Änderung", old.name);
        verify(em).flush();
        verify(em, never()).createNativeQuery(anyString());
    }
    @Test void staleRecipeIsRejectedBeforeChangingAnything() {
        EntityManager em = mock(EntityManager.class);
        RecipeService service = new RecipeService();
        ReflectionTestUtils.setField(service, "em", em);
        Recipe old = recipe("r"); old.version = 2;
        when(em.find(Recipe.class, "r", LockModeType.PESSIMISTIC_WRITE)).thenReturn(old);
        var input = new Input.RecipeData("Änderung", "1", "Neu", "", "", List.of(), 1L);
        assertThrows(ApiException.class, () -> service.update("r", input));
        assertEquals("r", old.name);
        verify(em, never()).flush();
    }
    @Test void planReadDeclaresSnapshotIsolationAndWritesDeclareFreshStatementSnapshots() throws Exception {
        assertEquals(Isolation.REPEATABLE_READ, PlanService.class.getMethod("get", String.class)
                .getAnnotation(Transactional.class).isolation());
        assertTrue(PlanService.class.getMethod("get", String.class).getAnnotation(Transactional.class).readOnly());
        assertEquals(Isolation.READ_COMMITTED, PlanService.class.getMethod("create", Input.PlanData.class)
                .getAnnotation(Transactional.class).isolation());
        assertEquals(Isolation.READ_COMMITTED, RecipeService.class.getMethod("update", String.class, Input.RecipeData.class)
                .getAnnotation(Transactional.class).isolation());
    }
}
