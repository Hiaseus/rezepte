package de.wochenplan.imports;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class RecipeJsonLdParserTest {
    private final RecipeJsonLdParser parser = new RecipeJsonLdParser();

    @Test
    void extractsRecipeAndKeepsOriginalIngredientTextForCorrection() {
        String html = """
                <html><script type="application/ld+json">
                {
                  "@context":"https://schema.org",
                  "@graph":[
                    {"@type":"WebPage","name":"ignore"},
                    {"@type":"Recipe","name":"Tomatensuppe","recipeYield":"4 servings",
                     "recipeInstructions":[{"@type":"HowToStep","text":"Tomaten kochen."}],
                     "recipeIngredient":["400 g Tomaten","eine Prise Salz"]}
                  ]
                }
                </script></html>
                """;

        RecipeJsonLdParser.ParsedRecipe preview = parser.parse(html.getBytes(StandardCharsets.UTF_8), "text/html");

        assertEquals("Tomatensuppe", preview.name());
        assertEquals("4", preview.portions());
        assertEquals("Tomaten kochen.", preview.instructions());
        assertEquals(new ImportPreview.IngredientDraft("Tomaten", "400", "g", "400 g Tomaten"),
                preview.ingredients().get(0));
        assertEquals(new ImportPreview.IngredientDraft("Salz", "1", "Prise", "eine Prise Salz"),
                preview.ingredients().get(1));
        assertFalse(preview.warnings().stream().anyMatch(w -> w.contains("Rohangabe")));
    }

    @Test
    void missingAndAmbiguousFieldsRemainEmptyRatherThanInvented() {
        String json = """
                {"@type":"https://schema.org/Recipe","name":"Ein Rezept",
                 "recipeYield":"ca. vier","recipeIngredient":["Salz nach Geschmack"]}
                """;

        RecipeJsonLdParser.ParsedRecipe recipe =
                parser.parse(json.getBytes(StandardCharsets.UTF_8), "application/ld+json");

        assertEquals("", recipe.portions());
        assertEquals("", recipe.instructions());
        assertEquals("", recipe.ingredients().get(0).amount());
        assertEquals("", recipe.ingredients().get(0).unit());
        assertEquals("Salz nach Geschmack", recipe.ingredients().get(0).raw());
        assertFalse(recipe.warnings().isEmpty());
    }

    @Test
    void doesNotGuessDescriptorAsUnitOrRoundRecurringFractions() {
        String json = """
                {"@type":"Recipe","name":"Test","recipeIngredient":["2 large eggs","1/3 cup flour","1,000 g sugar"]}
                """;

        RecipeJsonLdParser.ParsedRecipe recipe =
                parser.parse(json.getBytes(StandardCharsets.UTF_8), "application/ld+json");

        assertEquals("", recipe.ingredients().get(0).amount());
        assertEquals("2 large eggs", recipe.ingredients().get(0).raw());
        assertEquals("", recipe.ingredients().get(1).amount());
        assertEquals("1/3 cup flour", recipe.ingredients().get(1).raw());
        assertEquals("", recipe.ingredients().get(2).amount());
        assertEquals("1,000 g sugar", recipe.ingredients().get(2).raw());
    }

    @Test
    void recognizesCountableIngredientsWithoutUnitAndPreservesModifiers() {
        String json = """
                {"@type":"Recipe","name":"Test","recipeIngredient":[
                  "3 kleine Birnen, entkernt","2 Eier (Größe M)","1/2 Zwiebel"
                ]}
                """;

        RecipeJsonLdParser.ParsedRecipe recipe =
                parser.parse(json.getBytes(StandardCharsets.UTF_8), "application/ld+json");

        assertEquals(new ImportPreview.IngredientDraft(
                "kleine Birnen, entkernt", "3", "Stück", "3 kleine Birnen, entkernt"),
                recipe.ingredients().get(0));
        assertEquals(new ImportPreview.IngredientDraft(
                "Eier (Größe M)", "2", "Stück", "2 Eier (Größe M)"),
                recipe.ingredients().get(1));
        assertEquals(new ImportPreview.IngredientDraft(
                "Zwiebel", "0.5", "Stück", "1/2 Zwiebel"),
                recipe.ingredients().get(2));
    }

    @Test
    void recognizesPinchAmountsWithoutGuessingOtherAmbiguousAmounts() {
        String json = """
                {"@type":"Recipe","name":"Test","recipeIngredient":[
                  "eine Prise Salz, fein","2 Prisen Pfeffer","2 Mehl","2 nach Bedarf","1/3 Ei"
                ]}
                """;

        RecipeJsonLdParser.ParsedRecipe recipe =
                parser.parse(json.getBytes(StandardCharsets.UTF_8), "application/ld+json");

        assertEquals(new ImportPreview.IngredientDraft(
                "Salz, fein", "1", "Prise", "eine Prise Salz, fein"),
                recipe.ingredients().get(0));
        assertEquals(new ImportPreview.IngredientDraft(
                "Pfeffer", "2", "Prisen", "2 Prisen Pfeffer"),
                recipe.ingredients().get(1));
        assertEquals("", recipe.ingredients().get(2).amount());
        assertEquals("2 Mehl", recipe.ingredients().get(2).raw());
        assertEquals("", recipe.ingredients().get(3).amount());
        assertEquals("2 nach Bedarf", recipe.ingredients().get(3).raw());
        assertEquals("", recipe.ingredients().get(4).amount());
        assertEquals("1/3 Ei", recipe.ingredients().get(4).raw());
    }

    @Test
    void preservesPreviouslySupportedUnitsWithCompoundNames() {
        String json = """
                {"@type":"Recipe","name":"Test","recipeIngredient":[
                  "200 g Gemüse-Mischung","100 g Joghurt mit Kräutern",
                  "100 g Joghurt (3,5%)"
                ]}
                """;

        RecipeJsonLdParser.ParsedRecipe recipe =
                parser.parse(json.getBytes(StandardCharsets.UTF_8), "application/ld+json");

        assertEquals(new ImportPreview.IngredientDraft(
                "Gemüse-Mischung", "200", "g", "200 g Gemüse-Mischung"), recipe.ingredients().get(0));
        assertEquals(new ImportPreview.IngredientDraft(
                "Joghurt mit Kräutern", "100", "g", "100 g Joghurt mit Kräutern"), recipe.ingredients().get(1));
        assertEquals(new ImportPreview.IngredientDraft(
                "Joghurt (3,5%)", "100", "g", "100 g Joghurt (3,5%)"), recipe.ingredients().get(2));
    }

    @Test
    void retainsRawTextWhenUnitlessCountOrInputLimitsAreAmbiguous() {
        String tooLongName = "2 " + "x".repeat(300) + " Eier";
        String overRawLimit = "2 " + "x".repeat(1200) + " Eier";
        String json = """
                {"@type":"Recipe","name":"Test","recipeIngredient":[%s,%s,"1,000 Eier","2 Eier und 1 Eigelb"]}
                """.formatted(quoteJson(tooLongName), quoteJson(overRawLimit));

        RecipeJsonLdParser.ParsedRecipe recipe =
                parser.parse(json.getBytes(StandardCharsets.UTF_8), "application/ld+json");

        assertEquals("", recipe.ingredients().get(0).amount());
        assertEquals(tooLongName, recipe.ingredients().get(0).raw());
        assertEquals("", recipe.ingredients().get(1).amount());
        assertEquals(1000, recipe.ingredients().get(1).raw().length());
        assertEquals("", recipe.ingredients().get(2).amount());
        assertEquals("1,000 Eier", recipe.ingredients().get(2).raw());
        assertEquals("", recipe.ingredients().get(3).amount());
        assertEquals("2 Eier und 1 Eigelb", recipe.ingredients().get(3).raw());
    }

    @Test
    void doesNotInferPieceForCountableWordsInsideCompoundsOrAlternatives() {
        String json = """
                {"@type":"Recipe","name":"Test","recipeIngredient":[
                  "2 Packungen Mehl mit Tomaten",
                  "2 g oder 3 g Salz",
                  "2 Eiernudeln mit Tomaten",
                  "2 Eier oder 3 Zwiebeln",
                  "2 Eier / 1 Zwiebel",
                  "2 Eier und Eigelb",
                  "2 Eier, Zwiebeln",
                  "2 Eier - 3 Zwiebeln",
                  "2 Eier bis 3 Zwiebeln",
                  "1-2 Birnen"
                ]}
                """;

        RecipeJsonLdParser.ParsedRecipe recipe =
                parser.parse(json.getBytes(StandardCharsets.UTF_8), "application/ld+json");

        assertEquals(new ImportPreview.IngredientDraft(
                "Mehl mit Tomaten", "2", "Packungen", "2 Packungen Mehl mit Tomaten"),
                recipe.ingredients().get(0));
        for (int i = 1; i < recipe.ingredients().size(); i++) {
            assertEquals("", recipe.ingredients().get(i).amount());
            assertEquals("", recipe.ingredients().get(i).unit());
        }
        assertEquals("2 g oder 3 g Salz", recipe.ingredients().get(1).raw());
        assertEquals("2 Eiernudeln mit Tomaten", recipe.ingredients().get(2).raw());
        assertEquals("2 Eier oder 3 Zwiebeln", recipe.ingredients().get(3).raw());
        assertEquals("2 Eier / 1 Zwiebel", recipe.ingredients().get(4).raw());
        assertEquals("2 Eier und Eigelb", recipe.ingredients().get(5).raw());
        assertEquals("2 Eier, Zwiebeln", recipe.ingredients().get(6).raw());
        assertEquals("2 Eier - 3 Zwiebeln", recipe.ingredients().get(7).raw());
        assertEquals("2 Eier bis 3 Zwiebeln", recipe.ingredients().get(8).raw());
        assertEquals("1-2 Birnen", recipe.ingredients().get(9).raw());
    }

    @Test
    void doesNotAcceptZeroNumeratorFractionsAsIngredientAmounts() {
        String json = """
                {"@type":"Recipe","name":"Test","recipeIngredient":["0/2 Ei","0/2 g Salz"]}
                """;

        RecipeJsonLdParser.ParsedRecipe recipe =
                parser.parse(json.getBytes(StandardCharsets.UTF_8), "application/ld+json");

        for (ImportPreview.IngredientDraft ingredient : recipe.ingredients()) {
            assertEquals("", ingredient.amount());
        }
        assertEquals("", recipe.ingredients().get(0).unit());
        assertEquals("0/2 Ei", recipe.ingredients().get(0).raw());
        assertEquals("", recipe.ingredients().get(1).unit());
        assertEquals("0/2 g Salz", recipe.ingredients().get(1).raw());
    }

    @Test
    void rejectsPageWithoutRecipeJsonLd() {
        ImportException failure = assertThrows(ImportException.class,
                () -> parser.parse("<html></html>".getBytes(StandardCharsets.UTF_8), "text/html"));
        assertEquals("PARSER", failure.code());
    }

    @Test
    void extractsRecipeFromJsonLdBlocksProvidedByBrowser() {
        RecipeJsonLdParser.ParsedRecipe recipe = parser.parseJsonLdBlocks(java.util.List.of(
                "{\"@type\":\"WebPage\",\"name\":\"Ignore\"}",
                """
                {"@type":"Recipe","name":"Browser-Rezept","recipeYield":"2",
                 "recipeInstructions":"Langsam garen.",
                 "recipeIngredient":["200 g Gemüse"]}
                """));

        assertEquals("Browser-Rezept", recipe.name());
        assertEquals("2", recipe.portions());
        assertEquals("Langsam garen.", recipe.instructions());
        assertEquals(new ImportPreview.IngredientDraft("Gemüse", "200", "g", "200 g Gemüse"),
                recipe.ingredients().getFirst());
    }

    @Test
    void rejectsTooManyJsonLdBlocksProvidedByBrowser() {
        ImportException failure = assertThrows(ImportException.class,
                () -> parser.parseJsonLdBlocks(java.util.Collections.nCopies(33, "{}")));
        assertEquals("PARSER", failure.code());
    }

    @Test
    void rejectsOversizedInputBeforeParsing() {
        byte[] oversized = new byte[SecureRecipeFetcher.MAX_RESPONSE_BYTES + 1];
        ImportException failure = assertThrows(ImportException.class,
                () -> parser.parse(oversized, "text/html"));
        assertEquals("PARSER", failure.code());
    }

    private String quoteJson(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
