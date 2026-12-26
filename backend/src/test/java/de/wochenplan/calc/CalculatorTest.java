package de.wochenplan.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CalculatorTest {
    @Test void variablePersonsAndGramThresholdsAreExact() {
        var tomato = ingredient("Tomaten", "400", "g");
        var a = new Calculator.Meal("same", "4", 3, List.of(tomato));
        var b = new Calculator.Meal("same", "4", 2, List.of(tomato));
        var result = Calculator.calculate(List.of(a, b));
        assertEquals("300", result.days().get(0).get(0).amount());
        assertEquals("200", result.days().get(1).get(0).amount());
        assertEquals("500", result.shoppingList().get(0).amount());
        var thresholds = new Calculator.Meal("t", "1", 1, List.of(
                ingredient("A", "0.499", "g"), ingredient("B", "0.5", "g"),
                ingredient("C", "1.5", "g"), ingredient("D", "0.499", "kg"),
                ingredient("E", "0.499", "G")));
        assertEquals(List.of("< 1", "1", "2", "0.499", "0.499"),
                Calculator.calculate(List.of(thresholds)).days().getFirst().stream()
                        .map(Calculator.DisplayIngredient::amount).toList());
        var tiny = new Calculator.Meal("t", "1", 1, List.of(ingredient("A", "0.4", "g")));
        var sum = Calculator.calculate(List.of(tiny, tiny));
        assertEquals("< 1", sum.days().getFirst().getFirst().amount());
        assertEquals("1", sum.shoppingList().getFirst().amount());
        assertThrows(IllegalArgumentException.class, () -> new Calculator.Meal("x", "1", 0, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new Calculator.Meal("x", "1", -1, List.of()));
        assertEquals("2147483647", Calculator.calculate(List.of(
                new Calculator.Meal("x", "1", Integer.MAX_VALUE, List.of(ingredient("A", "1", "g")))))
                .days().getFirst().getFirst().amount());
    }
    private static Calculator.Ingredient ingredient(String name, String amount, String unit) {
        return new Calculator.Ingredient(name, amount, unit);
    }

    private static Calculator.Meal meal(String id, String portions,
                                        Calculator.Ingredient... ingredients) {
        return new Calculator.Meal(id, portions, 3, List.of(ingredients));
    }

    private static Calculator.DisplayIngredient display(String name, String amount, String unit) {
        return new Calculator.DisplayIngredient(name, amount, unit);
    }

    @Test
    void scalesToThreeFullPortionsAndAddsRepeatedRecipeAndOtherRecipes() {
        var tomato = meal("same", "4", ingredient("Tomaten", "400", "g"));
        var other = meal("other", "6", ingredient("tomaten", "100", "g"));
        var result = Calculator.calculate(List.of(tomato, tomato, other));
        assertEquals(List.of(display("Tomaten", "300", "g")), result.days().get(0));
        assertEquals(result.days().get(0), result.days().get(1));
        assertEquals(List.of(display("tomaten", "50", "g")), result.days().get(2));
        assertEquals(List.of(display("Tomaten", "650", "g")), result.shoppingList());
    }

    @Test
    void processesAllSevenOccurrencesEvenWhenTheyAreTheSameObject() {
        var result = Calculator.calculate(Collections.nCopies(7,
                meal("1", "4", ingredient("Tomaten", "400", "g"))));
        assertEquals(7, result.days().size());
        result.days().forEach(day -> assertEquals(List.of(display("Tomaten", "300", "g")), day));
        assertEquals(List.of(display("Tomaten", "2100", "g")), result.shoppingList());
    }

    @Test
    void neverUsesRoundedDailyAmountsInTheTotal() {
        var third = meal("1", "9", ingredient("A", "1", "kg"));
        var result = Calculator.calculate(List.of(third, third, third));
        result.days().forEach(day -> assertEquals("0.333", day.get(0).amount()));
        assertEquals("1", result.shoppingList().get(0).amount());
    }

    @Test
    void sumsDifferentDenominatorsExactlyBeforeHalfUpRounding() {
        // 1/3 + 1/6 = 1/2; daily displays would add to 0.500 here.
        var result = Calculator.calculate(List.of(
                meal("a", "9", ingredient("A", "1", "kg")),
                meal("b", "18", ingredient("a", "1", "kg"))));
        assertEquals("0.333", result.days().get(0).get(0).amount());
        assertEquals("0.167", result.days().get(1).get(0).amount());
        assertEquals("0.5", result.shoppingList().get(0).amount());
    }

    @Test
    void exactRationalArithmeticPreservesHalfUpTieAfterNonterminatingContributions() {
        // 1/3 + 1/6 + 0.0005 = 0.5005, an exact rounding tie.
        var result = Calculator.calculate(List.of(
                meal("a", "9", ingredient("A", "1", "kg")),
                meal("b", "18", ingredient("A", "1", "kg")),
                meal("c", "3", ingredient("A", "0.0005", "kg"))));
        assertEquals("0.501", result.shoppingList().get(0).amount());
    }

    @ParameterizedTest
    @CsvSource({
        "0.000000000000000000001, '< 0,001'",
        "0.000499999999999999999, '< 0,001'",
        "0.0005, 0.001",
        "0.000999, 0.001",
        "1.234499999999999999999, 1.234",
        "1.2345, 1.235",
        "1.9995, 2",
        "10.1000, 10.1",
        "1E+3, 1000",
        "1E-4, '< 0,001'",
        "123456789012345678901234567890.1235, 123456789012345678901234567890.124"
    })
    void formatsOnlyAtOutputWithHalfUpAndNoUnnecessaryZeroes(String amount, String expected) {
        var result = Calculator.calculate(List.of(meal("1", "3", ingredient("A", amount, "kg"))));
        assertEquals(expected, result.days().get(0).get(0).amount());
        assertEquals(expected, result.shoppingList().get(0).amount());
    }

    @Test
    void tinyDailyAmountsAccumulateWithoutBecomingZeroOrRoundedUp() {
        var tiny = meal("1", "3", ingredient("A", "0.0002", "kg"));
        var result = Calculator.calculate(Collections.nCopies(7, tiny));
        result.days().forEach(day -> assertEquals("< 0,001", day.get(0).amount()));
        assertEquals("0.001", result.shoppingList().get(0).amount());
        assertEquals("< 0,001", Calculator.calculate(List.of(tiny, tiny))
                .shoppingList().get(0).amount());
    }

    @Test
    void supportsFractionalPortionsAndAmountsWithoutBinaryFloatingPoint() {
        var result = Calculator.calculate(List.of(
                meal("a", "0.3", ingredient("A", "0.1", "kg")),
                meal("b", "2.5", ingredient("B", "1.25", "kg"))));
        assertEquals(List.of(display("A", "1", "kg"), display("B", "1.5", "kg")),
                result.shoppingList());
    }

    @Test
    void handlesScientificNotationForPortionsAndExactCancellationAcrossSevenDays() {
        var result = Calculator.calculate(Collections.nCopies(7,
                meal("a", "7E+0", ingredient("A", "1", "kg"))));
        result.days().forEach(day -> assertEquals("0.429", day.get(0).amount()));
        assertEquals("3", result.shoppingList().get(0).amount());
        assertEquals("0.03", Calculator.calculate(List.of(
                meal("b", "1E+2", ingredient("B", "1", "kg"))))
                .shoppingList().get(0).amount());
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "\t", "\n", "\r", "\u000B", "\u001C", "\u00A0",
        "\u1680", "\u2000", "\u2007", "\u2028", "\u2029", "\u202F", "\u205F", "\u3000"})
    void trimsUnicodeWhitespaceAtBothEdges(String whitespace) {
        var result = Calculator.calculate(List.of(meal("1", "3",
                ingredient(whitespace + "Tomaten" + whitespace, "1", "g"),
                ingredient("TOMATEN", "2", "g"))));
        assertEquals(List.of(display("Tomaten", "3", "g")), result.shoppingList());
        assertEquals("Tomaten", result.days().get(0).get(0).name());
    }

    @Test
    void javaCaseInsensitiveOrderIsNotLocaleLowercasingOrUnicodeCaseFolding() {
        var result = Calculator.calculate(List.of(meal("1", "3",
                ingredient("I", "1", "g"), ingredient("\u0131", "2", "g"),
                ingredient("\u0130", "3", "g"), ingredient("i", "4", "g"),
                ingredient("\u03A3", "1", "g"), ingredient("\u03C2", "2", "g"),
                ingredient("\u03C3", "3", "g"), ingredient("Straße", "1", "g"),
                ingredient("STRASSE", "2", "g"))));
        assertEquals(List.of(display("I", "10", "g"), display("\u03A3", "6", "g"),
                display("Straße", "1", "g"), display("STRASSE", "2", "g")),
                result.shoppingList());
    }

    @Test
    void doesNotNormalizeAccentsSynonymsPluralOrInternalWhitespace() {
        var names = List.of("Öl", "O\u0308l", "Tomate", "Tomaten", "rote Bohnen",
                "rote  Bohnen", "rote\u00A0Bohnen", "\u200BTomaten", "\uFEFFTomaten");
        var ingredients = names.stream().map(name -> ingredient(name, "1", "g")).toList();
        var result = Calculator.calculate(List.of(new Calculator.Meal("1", "3", 3, ingredients)));
        assertEquals(names.stream().map(name -> display(name, "1", "g")).toList(),
                result.shoppingList());
    }

    @Test
    void unitsAreExactAndNeverTrimmedConvertedOrCaseFolded() {
        var units = List.of("g", "G", "kg", " g", "g ", "g\u00A0");
        var result = Calculator.calculate(List.of(new Calculator.Meal("1", "3", 3,
                units.stream().map(unit -> ingredient("A", "1", unit)).toList())));
        assertEquals(units.stream().map(unit -> display("A", "1", unit)).toList(),
                result.shoppingList());
    }

    @Test
    void retainsFirstSpellingAndEncounterOrderNotAlphabeticalOrder() {
        var result = Calculator.calculate(List.of(
                meal("1", "3", ingredient(" Zwiebel ", "1", "g"),
                        ingredient("Apfel", "2", "kg"), ingredient("ZWIEBEL", "3", "g")),
                meal("2", "3", ingredient("apfel", "4", "kg"),
                        ingredient("Zwiebel", "5", "kg"), ingredient("Banane", "6", "g"))));
        assertEquals(List.of(display("Zwiebel", "4", "g"), display("Apfel", "6", "kg"),
                display("Zwiebel", "5", "kg"), display("Banane", "6", "g")),
                result.shoppingList());
        assertEquals(List.of(display("Zwiebel", "1", "g"), display("Apfel", "2", "kg"),
                display("ZWIEBEL", "3", "g")), result.days().get(0));
    }

    @Test
    void recipeIdsDoNotDeduplicateOrCacheAmounts() {
        var result = Calculator.calculate(List.of(
                meal("same", "3", ingredient("A", "1", "g")),
                meal("same", "6", ingredient("A", "4", "g"))));
        assertEquals("3", result.shoppingList().get(0).amount());
    }

    @Test
    void emptyInputsReturnEmptyOutputsAndEmptyMealsRetainTheirDay() {
        assertEquals(new Calculator.Result(List.of(), List.of()), Calculator.calculate(List.of()));
        assertEquals(new Calculator.Result(List.of(List.of()), List.of()),
                Calculator.calculate(List.of(meal("1", "3"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "-0.001", "NaN", "Infinity", "1/3", "0,5", "", " 1 "})
    void rejectsInvalidOrNonpositiveAmountsAndPortions(String number) {
        assertThrows(IllegalArgumentException.class, () -> Calculator.calculate(
                List.of(meal("1", "3", ingredient("A", number, "g")))));
        assertThrows(IllegalArgumentException.class, () -> Calculator.calculate(
                List.of(meal("1", number, ingredient("A", "1", "g")))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t\n", "\u00A0\u202F\u3000"})
    void rejectsBlankNamesAndUnits(String blank) {
        assertThrows(IllegalArgumentException.class, () -> Calculator.calculate(
                List.of(meal("1", "3", ingredient(blank, "1", "g")))));
        assertThrows(IllegalArgumentException.class, () -> Calculator.calculate(
                List.of(meal("1", "3", ingredient("A", "1", blank)))));
    }

    @Test
    void rejectsNullInputsRatherThanInventingValues() {
        assertThrows(NullPointerException.class, () -> Calculator.calculate(null));
        assertThrows(NullPointerException.class, () -> Calculator.calculate(Collections.singletonList(null)));
        assertThrows(NullPointerException.class, () -> new Calculator.Meal("1", "3", 3, null));
        assertThrows(NullPointerException.class, () -> new Calculator.Meal("1", "3", 3,
                Collections.singletonList(null)));
        assertThrows(NullPointerException.class, () -> Calculator.calculate(
                List.of(meal("1", null, ingredient("A", "1", "g")))));
        assertThrows(NullPointerException.class, () -> Calculator.calculate(
                List.of(meal("1", "3", ingredient(null, "1", "g")))));
        assertThrows(NullPointerException.class, () -> Calculator.calculate(
                List.of(meal("1", "3", ingredient("A", null, "g")))));
        assertThrows(NullPointerException.class, () -> Calculator.calculate(
                List.of(meal("1", "3", ingredient("A", "1", null)))));
    }

    @Test
    void inputAndOutputListsAreDefensiveAndCalculationHasNoSharedState() {
        var ingredients = new ArrayList<>(List.of(ingredient("A", "1", "g")));
        var meal = new Calculator.Meal("1", "3", 3, ingredients);
        ingredients.clear();
        assertEquals(1, meal.ingredients().size());
        assertThrows(UnsupportedOperationException.class, () -> meal.ingredients().clear());
        var meals = new ArrayList<>(List.of(meal));
        var result = Calculator.calculate(meals);
        meals.clear();
        assertEquals(List.of(display("A", "1", "g")), result.shoppingList());
        assertThrows(UnsupportedOperationException.class, () -> result.days().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.days().get(0).clear());
        assertThrows(UnsupportedOperationException.class, () -> result.shoppingList().clear());
        assertEquals(result, Calculator.calculate(List.of(meal)));
        assertEquals(List.of(), Calculator.calculate(List.of()).shoppingList());
    }

    @Test
    void resultConstructorAlsoDefensivelyCopiesNestedLists() {
        var day = new ArrayList<>(List.of(display("A", "1", "g")));
        var days = new ArrayList<List<Calculator.DisplayIngredient>>(List.of(day));
        var shopping = new ArrayList<>(day);
        var result = new Calculator.Result(days, shopping);
        day.clear();
        days.clear();
        shopping.clear();
        assertEquals(List.of(List.of(display("A", "1", "g"))), result.days());
        assertEquals(List.of(display("A", "1", "g")), result.shoppingList());
    }

    @Test
    void concurrentCallsDoNotShareAggregationState() {
        var meals = Collections.nCopies(7,
                meal("1", "7", ingredient("A", "1", "g")));
        var expected = Calculator.calculate(meals);
        IntStream.range(0, 100).parallel().forEach(index -> {
            assertEquals(expected, Calculator.calculate(meals));
            assertEquals(List.of(display("B", "2", "kg")), Calculator.calculate(
                    List.of(meal("2", "3", ingredient("B", "2", "kg")))).shoppingList());
        });
    }
}
