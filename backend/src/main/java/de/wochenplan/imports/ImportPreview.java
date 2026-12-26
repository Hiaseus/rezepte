package de.wochenplan.imports;

import java.util.List;

/**
 * An unsaved, user-correctable recipe draft returned by the import preview.
 */
public record ImportPreview(
        String name,
        String portions,
        String instructions,
        String sourceUrl,
        String sourceNote,
        List<IngredientDraft> ingredients,
        List<String> warnings) {

    public ImportPreview {
        ingredients = List.copyOf(ingredients);
        warnings = List.copyOf(warnings);
    }

    public record IngredientDraft(String name, String amount, String unit, String raw) {
    }
}
