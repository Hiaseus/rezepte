package de.wochenplan.api;

import com.fasterxml.jackson.databind.JsonNode;
import de.wochenplan.domain.Recipe;
import de.wochenplan.domain.WeekPlan;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Strict JSON types and bounded, lossless decimal strings; validation precedes mutation. */
public final class Input {
    private final Map<String, String> errors = new LinkedHashMap<>();
    public record RecipeData(String name, String portions, String instructions,
                             String sourceUrl, String sourceNote, List<Recipe.Ingredient> ingredients, Long version) {}
    public record PlanData(LocalDate startDate, List<WeekPlan.Entry> entries, Long version) {}

    public RecipeData recipe(JsonNode root, boolean update) {
        object(root);
        String name = text(root, "name", "name", 255, true);
        String portions = decimal(root, "portions", "portions");
        String instructions = text(root, "instructions", "instructions", 20000, true);
        String url = text(root, "sourceUrl", "sourceUrl", 2048, false);
        String note = text(root, "sourceNote", "sourceNote", 5000, false);
        List<Recipe.Ingredient> ingredients = new ArrayList<>();
        JsonNode list = root.path("ingredients");
        if (!list.isArray() || list.isEmpty() || list.size() > 200) {
            errors.put("ingredients", "Bitte 1 bis 200 Zutaten angeben.");
        } else {
            for (int n = 0; n < list.size(); n++) {
                JsonNode i = list.get(n); String p = "ingredients[" + n + "].";
                ingredients.add(new Recipe.Ingredient(text(i, "name", p + "name", 255, true),
                        decimal(i, "amount", p + "amount"), text(i, "unit", p + "unit", 40, true)));
            }
        }
        Long version = version(root, update);
        finish();
        return new RecipeData(name, portions, instructions, url, note, ingredients, version);
    }

    public PlanData plan(JsonNode root, boolean update) {
        object(root);
        String date = text(root, "startDate", "startDate", 10, true);
        LocalDate start = null;
        try {
            if (!date.matches("\\d{4}-\\d{2}-\\d{2}")) throw new IllegalArgumentException();
            start = LocalDate.parse(date);
            if (start.getYear() < 1 || start.plusDays(6).getYear() > 9999) throw new IllegalArgumentException();
        } catch (Exception e) { errors.put("startDate", "Bitte gültiges Datum im Format YYYY-MM-DD angeben."); }
        List<WeekPlan.Entry> entries = new ArrayList<>();
        JsonNode list = root.path("entries");
        Set<Integer> offsets = new HashSet<>();
        if (!list.isArray() || list.size() != 7) errors.put("entries", "Genau sieben Tage sind erforderlich.");
        else for (int n = 0; n < 7; n++) {
            JsonNode entry = list.get(n); JsonNode offset = entry.path("offset");
            String p = "entries[" + n + "].";
            int value = offset.asInt(-1);
            if (!offset.isIntegralNumber() || !offset.canConvertToInt() || value < 0 || value > 6 || !offsets.add(value))
                errors.put(p + "offset", "Die Offsets 0 bis 6 müssen jeweils genau einmal vorkommen.");
            JsonNode count = entry.path("personCount");
            if (!count.isIntegralNumber() || !count.canConvertToInt() || count.intValue() <= 0)
                errors.put(p + "personCount", "Bitte eine positive ganze Personenzahl angeben.");
            entries.add(new WeekPlan.Entry(value, text(entry, "recipeId", p + "recipeId", 64, true),
                    count.asInt()));
        }
        Long version = version(root, update);
        finish();
        return new PlanData(start, entries, version);
    }
    private void object(JsonNode root) {
        if (root == null || !root.isObject())
            throw new ApiException(400, "VALIDATION", "Bitte ein JSON-Objekt senden.", Map.of());
    }
    private String text(JsonNode root, String key, String field, int max, boolean required) {
        JsonNode value = root.path(key);
        if (!required && (value.isMissingNode() || value.isNull())) return "";
        if (!value.isTextual() || value.textValue().length() > max
                || (required && value.textValue().codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c)))) {
            errors.put(field, "Bitte " + (required ? "einen nicht leeren Text" : "Text") + " mit höchstens " + max + " Zeichen angeben.");
            return "";
        }
        return value.textValue();
    }
    private String decimal(JsonNode root, String key, String field) {
        String value = text(root, key, field, 40, true);
        try {
            if (!value.matches("[0-9]{1,12}(\\.[0-9]{1,12})?") || new BigDecimal(value).signum() <= 0)
                throw new IllegalArgumentException();
        } catch (Exception e) { errors.put(field, "Bitte eine positive Dezimalzahl als Text mit maximal 12 Vor- und 12 Nachkommastellen angeben."); }
        return value;
    }
    private Long version(JsonNode root, boolean update) {
        if (!update) return null;
        JsonNode value = root.path("version");
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 0) {
            errors.put("version", "Bitte die gelesene Version angeben."); return null;
        }
        return value.longValue();
    }
    private void finish() {
        if (!errors.isEmpty()) throw new ApiException(400, "VALIDATION", "Bitte die markierten Eingaben korrigieren.", errors);
    }
}
