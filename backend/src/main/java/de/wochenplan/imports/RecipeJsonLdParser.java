package de.wochenplan.imports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded JSON-LD schema.org/Recipe extraction. Unrecognized amounts remain raw. */
final class RecipeJsonLdParser {
    private static final int MAX_HTML_BYTES = 2 * 1024 * 1024;
    private static final int MAX_JSON_LD_BLOCKS = 32;
    private static final int MAX_INGREDIENTS = 200;
    private static final int MAX_TEXT = 20_000;
    private static final Set<String> KNOWN_UNITS = Set.of(
            "g", "kg", "mg", "ml", "l", "cl", "dl", "oz", "lb",
            "tsp", "tsps", "tbsp", "tbsps", "cup", "cups", "teaspoon", "teaspoons",
            "tablespoon", "tablespoons", "stück", "stücke", "stk", "el", "tl",
            "bund", "dose", "dosen", "packung", "packungen", "pck", "zehe", "zehen",
            "pinch", "pinches", "prise", "prisen", "messerspitze", "messerspitzen",
            "handvoll", "clove", "cloves");
    private static final Set<String> COUNTABLE_INGREDIENTS = Set.of(
            "ei", "eier",
            "zwiebel", "zwiebeln", "schalotte", "schalotten",
            "tomate", "tomaten", "kartoffel", "kartoffeln",
            "apfel", "äpfel", "aepfel", "birne", "birnen",
            "banane", "bananen", "orange", "orangen", "zitrone", "zitronen",
            "limette", "limetten", "avocado", "avocados", "gurke", "gurken",
            "lauch", "lauchzwiebel", "lauchzwiebeln",
            "frühlingszwiebel", "frühlingszwiebeln", "fruehlingszwiebel", "fruehlingszwiebeln",
            "karotte", "karotten", "möhre", "möhren", "moehre", "moehren",
            "paprika", "aubergine", "auberginen", "zucchini", "zucchinis",
            "kiwi", "kiwis", "mango", "mangos", "pfirsich", "pfirsiche",
            "nektarine", "nektarinen", "feige", "feigen", "radieschen",
            "kürbis", "kürbisse", "kuerbis", "kuerbisse",
            "chili", "chilis", "pilz", "pilze", "champignon", "champignons",
            "knoblauchzehe", "knoblauchzehen", "brötchen",
            "broetchen", "baguette", "baguettes", "tortilla", "tortillas");
    private static final Set<String> COUNTABLE_DESCRIPTORS = Set.of(
            "klein", "kleine", "kleiner", "kleines", "kleinen", "kleinem",
            "groß", "große", "großer", "großes", "großen", "großem",
            "gross", "grosse", "grosser", "grosses", "grossen", "grossem",
            "mittelgroß", "mittelgroße", "mittelgroßer", "mittelgroßes",
            "frisch", "frische", "frischer", "frisches", "frischen",
            "reif", "reife", "reifer", "reifes", "reifen",
            "rot", "rote", "roter", "rotes", "roten",
            "grün", "grüne", "grüner", "grünes", "grünen",
            "gelb", "gelbe", "gelber", "gelbes", "gelben",
            "halb", "halbe", "halbiert", "halbierte", "halbierten");
    private static final Pattern AMOUNT_PREFIX =
            Pattern.compile("^\\s*(\\d+(?:[.,]\\d+)?|\\d+\\s*/\\s*\\d+)\\s+([^\\s]+)\\s+(.+?)\\s*$");
    private static final Pattern AMOUNT_WITHOUT_UNIT =
            Pattern.compile("^\\s*(\\d+(?:[.,]\\d+)?|\\d+\\s*/\\s*\\d+)\\s+(.+?)\\s*$");
    private static final Pattern SINGLE_PINCH_PREFIX =
            Pattern.compile("^\\s*eine\\s+(Prise|Messerspitze)\\s+(.+?)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern WORD =
            Pattern.compile("[\\p{L}\\p{M}]+");
    private static final Pattern AMBIGUOUS_COMPOUND =
            Pattern.compile("(?iu)(?:\\b(?:und|oder|plus|mit|bis|wahlweise|alternativ)\\b"
                    + "|\\bbzw\\.?|[-/+&‐‑‒–—−]|(?<!\\d)[,;]\\s*\\d)");
    private static final Pattern AMBIGUOUS_UNIT_NAME =
            Pattern.compile("(?iu)^(?:oder|bis|wahlweise|alternativ)\\b"
                    + "|(?:(?<!\\d)[,;]|\\b(?:und|oder|plus|bis)\\b)\\s*\\d");
    private static final Pattern API_DECIMAL = Pattern.compile("[0-9]{1,12}(\\.[0-9]{1,12})?");
    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder()
                    .maxNestingDepth(64)
                    .maxStringLength(MAX_TEXT)
                    .maxNumberLength(100)
                    .build())
            .build());

    ParsedRecipe parse(byte[] html, String contentType) {
        if (html.length > MAX_HTML_BYTES) {
            throw new ImportException("PARSER", "Die Rezeptseite überschreitet das erlaubte Größenlimit.");
        }
        try {
            if (contentType.startsWith("application/ld+json")) {
                return parseJsonLdBlocks(List.of(new String(html, StandardCharsets.UTF_8)));
            }
            Document document = Jsoup.parse(new String(html, StandardCharsets.UTF_8));
            List<String> blocks = new ArrayList<>();
            for (Element script : document.select("script[type=application/ld+json]")) {
                if (blocks.size() >= MAX_JSON_LD_BLOCKS) {
                    throw new ImportException("PARSER", "Die Seite enthält zu viele JSON-LD-Blöcke.");
                }
                String json = script.data();
                blocks.add(json);
            }
            return parseJsonLdBlocks(blocks);
        } catch (ImportException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ImportException("PARSER", "Die Rezeptdaten konnten nicht sicher ausgewertet werden.");
        }
    }

    ParsedRecipe parseJsonLdBlocks(List<String> blocks) {
        if (blocks == null || blocks.size() > MAX_JSON_LD_BLOCKS) {
            throw new ImportException("PARSER", "Die Seite enthält zu viele JSON-LD-Blöcke.");
        }
        try {
            for (String json : blocks) {
                if (json == null || json.length() > MAX_TEXT) {
                    continue;
                }
                JsonNode root;
                try {
                    root = JSON.readTree(json);
                } catch (IOException ignored) {
                    continue;
                }
                JsonNode recipe = findRecipe(root);
                if (recipe != null) {
                    return extract(recipe);
                }
            }
        } catch (ImportException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ImportException("PARSER", "Die Rezeptdaten konnten nicht sicher ausgewertet werden.");
        }
        throw new ImportException("PARSER", "Auf der Seite wurde kein unterstütztes schema.org/Recipe gefunden.");
    }

    private JsonNode findRecipe(JsonNode root) {
        if (root == null) {
            return null;
        }
        ArrayDeque<NodeDepth> pending = new ArrayDeque<>();
        pending.push(new NodeDepth(root, 0));
        int visited = 0;
        while (!pending.isEmpty()) {
            NodeDepth current = pending.pop();
            if (++visited > 20_000 || current.depth() > 64) {
                throw new ImportException("PARSER", "Die JSON-LD-Struktur überschreitet das erlaubte Limit.");
            }
            JsonNode node = current.node();
            if (node.isObject() && isRecipe(node.get("@type"))) {
                return node;
            }
            if (node.isObject()) {
                Iterator<JsonNode> values = node.elements();
                while (values.hasNext()) {
                    pending.push(new NodeDepth(values.next(), current.depth() + 1));
                }
            } else if (node.isArray()) {
                for (JsonNode child : node) {
                    pending.push(new NodeDepth(child, current.depth() + 1));
                }
            }
        }
        return null;
    }

    private boolean isRecipe(JsonNode type) {
        if (type == null) {
            return false;
        }
        if (type.isArray()) {
            for (JsonNode entry : type) {
                if (isRecipe(entry)) {
                    return true;
                }
            }
            return false;
        }
        if (!type.isTextual()) {
            return false;
        }
        String value = type.asText();
        return value.equalsIgnoreCase("Recipe") || value.toLowerCase(Locale.ROOT).endsWith("/recipe");
    }

    private ParsedRecipe extract(JsonNode recipe) {
        if (recipe == null) {
            throw new ImportException("PARSER", "Auf der Seite wurde kein unterstütztes schema.org/Recipe gefunden.");
        }
        List<String> warnings = new ArrayList<>();
        String name = scalar(recipe.get("name"));
        boolean nameTooLong = name.length() > 255;
        if (nameTooLong) name = "";
        String portions = extractPortions(recipe.get("recipeYield"));
        String instructions = extractInstructions(recipe.get("recipeInstructions"));
        List<ImportPreview.IngredientDraft> ingredients = extractIngredients(recipe.get("recipeIngredient"));
        if (name.isBlank()) warnings.add("Der Rezeptname fehlt und muss ergänzt werden.");
        if (nameTooLong) warnings.add("Der Rezeptname überschreitet 255 Zeichen und muss manuell korrigiert werden.");
        if (portions.isBlank()) warnings.add("Die Portionszahl fehlt oder ist nicht eindeutig und muss ergänzt werden.");
        if (instructions.isBlank()) warnings.add("Die Zubereitung fehlt und muss ergänzt werden.");
        if (instructions.length() == MAX_TEXT) {
            warnings.add("Die Zubereitung erreicht das API-Limit von 20.000 Zeichen; bitte auf Vollständigkeit prüfen.");
        }
        if (ingredients.isEmpty()) warnings.add("Die Seite enthält keine Rezeptzutaten; füge sie manuell hinzu.");
        if (ingredients.stream().anyMatch(i -> i.amount().isBlank() || i.unit().isBlank())) {
            warnings.add("Mindestens eine Zutatenmenge oder Einheit blieb als Rohangabe zur manuellen Prüfung erhalten.");
        }
        if (ingredients.stream().anyMatch(i -> i.raw().length() == 1000)) {
            warnings.add("Mindestens eine Zutaten-Rohangabe erreicht das Importlimit; bitte auf Vollständigkeit prüfen.");
        }
        return new ParsedRecipe(name, portions, instructions, ingredients, warnings);
    }

    private String extractPortions(JsonNode node) {
        if (node != null && node.isArray() && node.size() != 1) return "";
        String raw = scalar(node);
        Matcher matcher = Pattern.compile("^\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:servings?|portions?)?\\s*$",
                Pattern.CASE_INSENSITIVE).matcher(raw);
        if (!matcher.matches() || ambiguousDecimalNotation(matcher.group(1))) {
            return "";
        }
        try {
            BigDecimal number = new BigDecimal(matcher.group(1).replace(',', '.'));
            String normalized = number.stripTrailingZeros().toPlainString();
            return number.signum() > 0 && API_DECIMAL.matcher(normalized).matches() ? normalized : "";
        } catch (NumberFormatException ignored) {
            return "";
        }
    }

    private String extractInstructions(JsonNode node) {
        List<String> result = new ArrayList<>();
        appendInstructions(node, result, 0);
        return bounded(String.join("\n", result), MAX_TEXT);
    }

    private void appendInstructions(JsonNode node, List<String> result, int depth) {
        if (node == null || depth > 16 || result.size() >= 200) return;
        if (node.isArray()) {
            for (JsonNode item : node) appendInstructions(item, result, depth + 1);
        } else if (node.isObject()) {
            String text = scalar(node.has("text") ? node.get("text") : node.get("name"));
            if (!text.isBlank()) result.add(text);
            else if (node.has("@graph")) appendInstructions(node.get("@graph"), result, depth + 1);
        } else if (node.isTextual()) {
            String text = bounded(node.asText().trim(), MAX_TEXT);
            if (!text.isBlank()) result.add(text);
        }
    }

    private List<ImportPreview.IngredientDraft> extractIngredients(JsonNode node) {
        List<String> rawIngredients = new ArrayList<>();
        collectStrings(node, rawIngredients, 0);
        List<ImportPreview.IngredientDraft> result = new ArrayList<>();
        for (String raw : rawIngredients) {
            if (result.size() >= MAX_INGREDIENTS) break;
            String text = bounded(raw.trim(), 1000);
            if (text.isBlank()) continue;
            Matcher matcher = AMOUNT_PREFIX.matcher(text);
            if (matcher.matches()) {
                String amount = ambiguousDecimalNotation(matcher.group(1)) ? "" : normalizeAmount(matcher.group(1));
                String unit = matcher.group(2).trim();
                String name = matcher.group(3).trim();
                if (!amount.isBlank() && KNOWN_UNITS.contains(unit.toLowerCase(Locale.ROOT))
                        && !name.isBlank() && name.length() <= 255 && unit.length() <= 40
                        && !AMBIGUOUS_UNIT_NAME.matcher(name).find()) {
                    result.add(new ImportPreview.IngredientDraft(name, amount, unit, text));
                    continue;
                }
            }
            Matcher singlePinch = SINGLE_PINCH_PREFIX.matcher(text);
            if (singlePinch.matches()) {
                String unit = singlePinch.group(1);
                String name = singlePinch.group(2).trim();
                if (!name.isBlank() && name.length() <= 255) {
                    result.add(new ImportPreview.IngredientDraft(name, "1", unit, text));
                    continue;
                }
            }
            Matcher amountWithoutUnit = AMOUNT_WITHOUT_UNIT.matcher(text);
            if (amountWithoutUnit.matches()) {
                String rawAmount = amountWithoutUnit.group(1);
                String name = amountWithoutUnit.group(2).trim();
                String amount = ambiguousDecimalNotation(rawAmount) ? "" : normalizeAmount(rawAmount);
                if (!amount.isBlank() && name.length() <= 255
                        && !isAmbiguousIngredientPhrase(name)
                        && isCountableIngredient(name)) {
                    result.add(new ImportPreview.IngredientDraft(name, amount, "Stück", text));
                    continue;
                }
            }
            result.add(new ImportPreview.IngredientDraft("", "", "", text));
        }
        return result;
    }

    private boolean isCountableIngredient(String name) {
        String ingredientHead = name.split("[,;]", 2)[0].toLowerCase(Locale.ROOT);
        Matcher words = WORD.matcher(ingredientHead);
        boolean foundIngredient = false;
        while (words.find()) {
            String word = words.group();
            if (COUNTABLE_INGREDIENTS.contains(word)) {
                foundIngredient = true;
                break;
            }
            if (!COUNTABLE_DESCRIPTORS.contains(word)) {
                return false;
            }
        }
        return foundIngredient;
    }

    private boolean isAmbiguousIngredientPhrase(String name) {
        if (AMBIGUOUS_COMPOUND.matcher(name).find()) {
            return true;
        }
        String[] parts = name.split("[,;]", -1);
        for (int i = 1; i < parts.length; i++) {
            if (isCountableIngredient(parts[i])) {
                return true;
            }
        }
        return false;
    }

    private void collectStrings(JsonNode node, List<String> result, int depth) {
        if (node == null || depth > 16 || result.size() >= MAX_INGREDIENTS) return;
        if (node.isTextual()) result.add(node.asText());
        else if (node.isArray()) for (JsonNode child : node) collectStrings(child, result, depth + 1);
    }

    private String normalizeAmount(String amount) {
        String value = amount.replace(',', '.').replaceAll("\\s*/\\s*", "/");
        try {
            if (value.contains("/")) {
                String[] parts = value.split("/", -1);
                BigDecimal numerator = new BigDecimal(parts[0]);
                BigDecimal denominator = new BigDecimal(parts[1]);
                if (numerator.signum() <= 0 || denominator.signum() <= 0) return "";
                String normalized = numerator.divide(denominator).stripTrailingZeros().toPlainString();
                return API_DECIMAL.matcher(normalized).matches() ? normalized : "";
            }

            BigDecimal decimal = new BigDecimal(value);
            String normalized = decimal.stripTrailingZeros().toPlainString();
            return decimal.signum() > 0 && API_DECIMAL.matcher(normalized).matches() ? normalized : "";
        } catch (NumberFormatException | ArithmeticException e) {
            return "";
        }
    }

    private boolean ambiguousDecimalNotation(String value) {
        return value.matches("\\d+[.,][0-9]{3}");
    }

    private String scalar(JsonNode node) {
        if (node == null || node.isNull()) return "";
        if (node.isTextual() || node.isNumber()) return bounded(node.asText().trim(), MAX_TEXT);
        if (node.isArray() && node.size() > 0) return scalar(node.get(0));
        return "";
    }

    private String bounded(String value, int limit) {
        return value.length() <= limit ? value : value.substring(0, limit);
    }

    record ParsedRecipe(String name, String portions, String instructions,
                        List<ImportPreview.IngredientDraft> ingredients, List<String> warnings) {
        ParsedRecipe {
            ingredients = List.copyOf(ingredients);
            warnings = List.copyOf(warnings);
        }
    }

    private record NodeDepth(JsonNode node, int depth) {}
}
