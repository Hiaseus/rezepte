package de.wochenplan.calc;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Pure, stateless calculation for the person count of each meal.
 *
 * <p>Inputs are finite, positive decimal strings. Only output is rounded:
 * HALF_UP to whole grams for exactly {@code g}, otherwise three decimal places,
 * without trailing zeroes. Positive amounts rounding to zero are displayed as
 * {@code < 1} or {@code < 0,001}, respectively. Daily rounding never
 * contributes to shopping totals.
 *
 * <p>Meal and ingredient order is retained. Shopping groups retain first
 * occurrence order and the first trimmed spelling; names compare using
 * {@link String#CASE_INSENSITIVE_ORDER}, units compare exactly. Edge whitespace
 * means {@link Character#isWhitespace(int)} or {@link Character#isSpaceChar(int)};
 * internal whitespace, accents, and Unicode normalization are not changed.
 *
 * <p>The caller validates seven plan entries and recipe availability. This
 * kernel also accepts empty or shorter lists, does not deduplicate recipe IDs,
 * and rejects null values, blank names/units, and nonpositive numbers.
 * Input-size limits belong to the API validation layer.
 */
public final class Calculator {
    private static final Comparator<Key> KEY_ORDER =
            Comparator.comparing(Key::name, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(Key::unit);

    private Calculator() {
    }

    public record Ingredient(String name, String amount, String unit) {
    }

    public record Meal(String recipeId, String portions, int personCount, List<Ingredient> ingredients) {
        public Meal {
            if (personCount <= 0) throw new IllegalArgumentException("personCount must be positive");
            ingredients = List.copyOf(ingredients);
        }
    }

    public record DisplayIngredient(String name, String amount, String unit) {
    }

    public record Result(List<List<DisplayIngredient>> days,
                         List<DisplayIngredient> shoppingList) {
        public Result {
            days = days.stream().map(List::copyOf).toList();
            shoppingList = List.copyOf(shoppingList);
        }
    }

    public static Result calculate(List<Meal> meals) {
        Objects.requireNonNull(meals, "meals");
        List<List<DisplayIngredient>> days = new ArrayList<>();
        Map<Key, Total> groups = new TreeMap<>(KEY_ORDER);
        List<Total> firstOccurrences = new ArrayList<>();
        for (Meal meal : meals) {
            Objects.requireNonNull(meal, "meal");
            Rational portions = positiveDecimal(meal.portions(), "portions");
            List<DisplayIngredient> day = new ArrayList<>();
            for (Ingredient ingredient : meal.ingredients()) {
                String name = trimEdgeWhitespace(
                        Objects.requireNonNull(ingredient.name(), "ingredient name"));
                if (name.isEmpty()) {
                    throw new IllegalArgumentException("ingredient name must not be blank");
                }
                String unit = Objects.requireNonNull(ingredient.unit(), "ingredient unit");
                if (trimEdgeWhitespace(unit).isEmpty()) {
                    throw new IllegalArgumentException("ingredient unit must not be blank");
                }
                Rational amount = positiveDecimal(ingredient.amount(), "amount")
                        .timesPersonsDividedBy(meal.personCount(), portions);
                day.add(new DisplayIngredient(name, amount.display(unit), unit));
                Key key = new Key(name, unit);
                Total total = groups.get(key);
                if (total == null) {
                    total = new Total(key, amount);
                    groups.put(key, total);
                    firstOccurrences.add(total);
                } else {
                    total.amount = total.amount.plus(amount);
                }
            }
            days.add(day);
        }
        List<DisplayIngredient> shoppingList = firstOccurrences.stream()
                .map(total -> new DisplayIngredient(
                        total.key.name(), total.amount.display(total.key.unit()), total.key.unit()))
                .toList();
        return new Result(days, shoppingList);
    }

    private static Rational positiveDecimal(String value, String field) {
        Objects.requireNonNull(value, field);
        BigDecimal decimal;
        try {
            decimal = new BigDecimal(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(field + " must be a decimal number", ex);
        }
        if (decimal.signum() <= 0) {
            throw new IllegalArgumentException(field + " must be positive");
        }
        BigInteger numerator = decimal.unscaledValue();
        int scale = decimal.scale();
        if (scale < 0) {
            return new Rational(numerator.multiply(BigInteger.TEN.pow(Math.negateExact(scale))),
                    BigInteger.ONE);
        }
        return new Rational(numerator, BigInteger.TEN.pow(scale));
    }

    private static String trimEdgeWhitespace(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isEdgeWhitespace(value.codePointAt(start))) {
            start += Character.charCount(value.codePointAt(start));
        }
        while (end > start && isEdgeWhitespace(value.codePointBefore(end))) {
            end -= Character.charCount(value.codePointBefore(end));
        }
        return value.substring(start, end);
    }

    private static boolean isEdgeWhitespace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }

    private record Key(String name, String unit) {
    }

    private static final class Total {
        private final Key key;
        private Rational amount;

        private Total(Key key, Rational amount) {
            this.key = key;
            this.amount = amount;
        }
    }

    /** Reduced positive fraction; no finite division until display. */
    private record Rational(BigInteger numerator, BigInteger denominator) {
        private Rational {
            BigInteger gcd = numerator.gcd(denominator);
            numerator = numerator.divide(gcd);
            denominator = denominator.divide(gcd);
        }

        private Rational timesPersonsDividedBy(int personCount, Rational portions) {
            return new Rational(numerator.multiply(BigInteger.valueOf(personCount)).multiply(portions.denominator),
                    denominator.multiply(portions.numerator));
        }

        private Rational plus(Rational other) {
            BigInteger gcd = denominator.gcd(other.denominator);
            BigInteger leftFactor = other.denominator.divide(gcd);
            BigInteger rightFactor = denominator.divide(gcd);
            return new Rational(numerator.multiply(leftFactor)
                    .add(other.numerator.multiply(rightFactor)),
                    denominator.multiply(leftFactor));
        }

        private String display(String unit) {
            boolean grams = unit.equals("g");
            BigDecimal rounded = new BigDecimal(numerator)
                    .divide(new BigDecimal(denominator), grams ? 0 : 3, RoundingMode.HALF_UP);
            return rounded.signum() == 0 ? (grams ? "< 1" : "< 0,001")
                    : rounded.stripTrailingZeros().toPlainString();
        }
    }
}
