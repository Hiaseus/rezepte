package de.wochenplan.imports;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ImportPreviewServiceTest {
    @Test
    void acceptsRequestsWithAndWithoutLegacyRightsFieldButStillRejectsLocalTargets() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ImportPreviewController()).build();
        for (String body : List.of(
                "{\"url\":\"http://127.0.0.1/\"}",
                "{\"url\":\"http://127.0.0.1/\",\"rightsConfirmed\":false}",
                "{\"url\":\"http://127.0.0.1/\",\"rightsConfirmed\":true}")) {
            mvc.perform(post("/api/imports/preview").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("URL"));
        }
    }

    @Test
    void refusesLoopbackTargetsBeforeOpeningAnySocket() {
        ImportPreviewService service = new ImportPreviewService();

        ImportException failure = assertThrows(ImportException.class,
                () -> service.preview("http://127.0.0.1/recipe"));

        assertEquals("URL", failure.code());
    }

    @Test
    void previewsUrlAsUnsavedDraftWithoutRightsConfirmation() {
        SecureRecipeFetcher fetcher = mock(SecureRecipeFetcher.class);
        URI uri = URI.create("https://example.org/recipe");
        byte[] json = """
                {"@type":"Recipe","name":"Testgericht","recipeYield":"2",
                 "recipeInstructions":"Kochen.","recipeIngredient":["200 g Gemüse"]}
                """.getBytes(StandardCharsets.UTF_8);
        when(fetcher.fetchPage(uri)).thenReturn(
                new SecureRecipeFetcher.FetchResult(uri, "application/ld+json", json));

        ImportPreview preview = new ImportPreviewService(fetcher, new RecipeJsonLdParser()).preview(uri.toString());

        assertEquals("Testgericht", preview.name());
        assertEquals("200", preview.ingredients().getFirst().amount());
        assertTrue(preview.warnings().stream().noneMatch(w -> w.contains("Nutzungsrechte")));
        verify(fetcher).fetchPage(uri);
    }

    @Test
    void previewDtoMatchesTheImportApiContractAndIsAnUnsavedDraft() {
        ImportPreview preview = new ImportPreview("Name", "4", "Text", "https://example.org/r", "",
                List.of(new ImportPreview.IngredientDraft("", "", "", "ohne Menge")),
                List.of("Bitte prüfen."));

        assertEquals(List.of("name", "portions", "instructions", "sourceUrl", "sourceNote",
                        "ingredients", "warnings"),
                Arrays.stream(ImportPreview.class.getRecordComponents())
                        .map(component -> component.getName()).toList());
        assertEquals(List.of("name", "amount", "unit", "raw"),
                Arrays.stream(ImportPreview.IngredientDraft.class.getRecordComponents())
                        .map(component -> component.getName()).toList());
        assertEquals("", preview.ingredients().getFirst().amount());
        assertEquals("ohne Menge", preview.ingredients().getFirst().raw());
        assertFalse(preview.warnings().isEmpty());
    }
}
