package de.wochenplan.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InputTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private static final String RECIPE = """
        {"name":"Pasta","portions":"4","vegetarian":true,"instructions":"Kochen",
         "ingredients":[{"name":"Tomaten","amount":"400","unit":"g"}]}
        """;
    @Test void preservesStringsAndIngredientOrder() throws Exception {
        var input = new Input().recipe(mapper.readTree(RECIPE), false);
        assertEquals("4", input.portions());
        assertEquals("400", input.ingredients().getFirst().amount);
        assertEquals("", input.sourceUrl());
        assertEquals("", input.sourceNote());
    }
    @Test void validatesAllFieldsTogether() throws Exception {
        var root = mapper.readTree("""
            {"name":" ","portions":"0","vegetarian":"true","instructions":"",
             "ingredients":[{"name":"","amount":"-1","unit":""}]}
            """);
        ApiException error = assertThrows(ApiException.class, () -> new Input().recipe(root, true));
        assertEquals(400, error.status);
        assertTrue(error.fields.keySet().containsAll(java.util.List.of("name", "portions",
                "instructions", "ingredients[0].name", "ingredients[0].amount", "ingredients[0].unit", "version")));
    }
    @Test void rejectsNumericJsonAndScientificNotation() throws Exception {
        for (String value : java.util.List.of("4", "\"1e3\"", "\"0.0000000000001\"", "\"NaN\"", "\"-4\"")) {
            var root = mapper.readTree(RECIPE.replace("\"portions\":\"4\"", "\"portions\":" + value));
            assertThrows(ApiException.class, () -> new Input().recipe(root, false));
        }
    }
    @Test void rejectsUnicodeBlankAndEmptyIngredients() throws Exception {
        var root = mapper.readTree(RECIPE.replace("Pasta", "\u00a0\u2003"));
        assertThrows(ApiException.class, () -> new Input().recipe(root, false));
        var empty = mapper.readTree(RECIPE.replace("[{\"name\":\"Tomaten\",\"amount\":\"400\",\"unit\":\"g\"}]", "[]"));
        assertThrows(ApiException.class, () -> new Input().recipe(empty, false));
    }
    @Test void requiresExactlyDistinctOffsetsAndValidDate() throws Exception {
        var root = mapper.readTree("""
            {"startDate":"2026-02-30","entries":[
             {"offset":0,"recipeId":"r"},{"offset":0,"recipeId":"r"},{"offset":2,"recipeId":"r"},
             {"offset":3,"recipeId":"r"},{"offset":4,"recipeId":"r"},{"offset":5,"recipeId":"r"},
             {"offset":6,"recipeId":"r"}]}
            """);
        ApiException error = assertThrows(ApiException.class, () -> new Input().plan(root, false));
        assertTrue(error.fields.containsKey("startDate"));
        assertTrue(error.fields.containsKey("entries[1].offset"));
    }
    @Test void allowsRepeatingRecipeAndUnorderedOffsets() throws Exception {
        String entries = java.util.stream.IntStream.range(0, 7)
                .mapToObj(n -> "{\"offset\":" + (6 - n) + ",\"recipeId\":\"same\",\"personCount\":" + (n + 1) + "}")
                .collect(java.util.stream.Collectors.joining(","));
        var input = new Input().plan(mapper.readTree("{\"startDate\":\"2026-12-26\",\"version\":0,\"entries\":[" + entries + "]}"), true);
        assertEquals(7, input.entries().size());
        assertEquals(0, input.version());
        assertEquals(1, input.entries().getFirst().personCount);
    }
    @Test void requiresStrictIntegerPersonCountAtRequestIndex() throws Exception {
        for (String invalid : java.util.List.of("null", "true", "\"3\"", "3.0", "3e0", "0", "-1", "2147483648", "99999999999999999999999999999")) {
            String entries = java.util.stream.IntStream.range(0, 7).mapToObj(n ->
                    "{\"offset\":" + (6 - n) + ",\"recipeId\":\"r\"" +
                            (n == 1 ? ",\"personCount\":" + invalid : ",\"personCount\":1") + "}")
                    .collect(java.util.stream.Collectors.joining(","));
            var root = mapper.readTree("{\"startDate\":\"2026-12-26\",\"entries\":[" + entries + "]}");
            var error = assertThrows(ApiException.class, () -> new Input().plan(root, false), invalid);
            assertTrue(error.fields.containsKey("entries[1].personCount"), invalid);
        }
        String entries = java.util.stream.IntStream.range(0, 7).mapToObj(n ->
                "{\"offset\":" + n + ",\"recipeId\":\"r\"" +
                        (n == 1 ? "" : ",\"personCount\":" + (n == 2 ? "2147483647" : "1")) + "}")
                .collect(java.util.stream.Collectors.joining(","));
        var root = mapper.readTree("{\"startDate\":\"2026-12-26\",\"entries\":[" + entries + "]}");
        var error = assertThrows(ApiException.class, () -> new Input().plan(root, false));
        assertEquals(java.util.Set.of("entries[1].personCount"), error.fields.keySet());
        ((com.fasterxml.jackson.databind.node.ObjectNode) root.path("entries").get(1)).put("personCount", 1);
        assertEquals(Integer.MAX_VALUE, new Input().plan(root, false).entries().get(2).personCount);
    }
}
