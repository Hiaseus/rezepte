package de.wochenplan.api;

import de.wochenplan.service.PlanService;
import de.wochenplan.service.RecipeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.List;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ControllerTest {
    private RecipeService recipes;
    private PlanService plans;
    private MockMvc mvc;
    @BeforeEach void setup() {
        recipes = mock(RecipeService.class); plans = mock(PlanService.class);
        mvc = MockMvcBuilders.standaloneSetup(new RecipeController(recipes), new PlanController(plans))
                .setControllerAdvice(new ApiErrorHandler()).build();
    }
    @Test void invalidRecipeNeverCallsPersistence() throws Exception {
        mvc.perform(post("/api/recipes").contentType(MediaType.APPLICATION_JSON).content("""
            {"name":"","portions":4,"vegetarian":true,"instructions":"","ingredients":[]}
            """)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.fields.name").exists()).andExpect(jsonPath("$.fields.portions").exists());
        verifyNoInteractions(recipes);
    }
    @Test void malformedJsonIsStructuredAndDoesNotPersist() throws Exception {
        mvc.perform(post("/api/recipes").contentType(MediaType.APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.fields").isMap());
        verifyNoInteractions(recipes);
    }
    @Test void missingObjectAndInternalErrorsDoNotLeakDetails() throws Exception {
        when(recipes.get("missing")).thenThrow(ApiException.missing());
        when(recipes.get("broken")).thenThrow(new IllegalStateException("PRIVATE database password"));
        mvc.perform(get("/api/recipes/missing")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/recipes/broken")).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL"))
                .andExpect(jsonPath("$.message").value("Die Anfrage konnte nicht abgeschlossen werden. Bitte erneut versuchen."));
    }
    @Test void validRecipeUsesStringIdsAndAmounts() throws Exception {
        when(recipes.create(any())).thenReturn(new Views.RecipeView("opaque", 0, "Pasta", "4",
                "Kochen", "", "", List.of(new Views.Ingredient("Tomaten", "400", "g"))));
        mvc.perform(post("/api/recipes").contentType(MediaType.APPLICATION_JSON).content("""
            {"name":"Pasta","portions":"4","vegetarian":true,"instructions":"Kochen",
             "ingredients":[{"name":"Tomaten","amount":"400","unit":"g"}]}
            """)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value("opaque"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.vegetarian").doesNotExist())
                .andExpect(jsonPath("$.portions").isString())
                .andExpect(jsonPath("$.ingredients[0].amount").isString());
    }
    @Test void incompletePlanAndMissingUpdateVersionAreRejectedBeforeWrite() throws Exception {
        mvc.perform(post("/api/plans").contentType(MediaType.APPLICATION_JSON).content("""
            {"startDate":"2026-12-26","entries":[]}
            """)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.entries").exists());
        mvc.perform(put("/api/recipes/id").contentType(MediaType.APPLICATION_JSON).content("""
            {"name":"Pasta","portions":"4","vegetarian":true,"instructions":"Kochen",
             "ingredients":[{"name":"Tomaten","amount":"400","unit":"g"}]}
            """)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.version").exists());
        verifyNoInteractions(recipes, plans);
    }
    @Test void conflictsAreStructured() throws Exception {
        when(recipes.update(eq("id"), any())).thenThrow(ApiException.conflict("Bitte neu laden."));
        mvc.perform(put("/api/recipes/id").contentType(MediaType.APPLICATION_JSON).content("""
            {"version":0,"name":"Pasta","portions":"4","vegetarian":true,"instructions":"Kochen",
             "ingredients":[{"name":"Tomaten","amount":"400","unit":"g"}]}
            """)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.fields").isMap());
    }
}
