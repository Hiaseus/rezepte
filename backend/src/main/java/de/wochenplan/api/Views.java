package de.wochenplan.api;

import de.wochenplan.calc.Calculator;
import de.wochenplan.domain.Recipe;
import java.time.LocalDate;
import java.util.List;

public final class Views {
    private Views() {}
    public record Ingredient(String name, String amount, String unit) {}
    public record RecipeView(String id, long version, String name, String portions,
                             String instructions, String sourceUrl,
                             String sourceNote, List<Ingredient> ingredients) {
        public static RecipeView of(Recipe r) {
            return new RecipeView(r.id, r.version, r.name, r.portions,
                    r.instructions, r.sourceUrl, r.sourceNote,
                    r.ingredients.stream().map(i -> new Ingredient(i.name, i.amount, i.unit)).toList());
        }
    }
    public record PlanSummary(String id, long version, LocalDate startDate) {}
    public record Day(int offset, LocalDate date, String recipeId, int personCount, String recipeName,
                      String instructions, List<Calculator.DisplayIngredient> ingredients) {}
    public record PlanView(String id, long version, LocalDate startDate, List<Day> days,
                           List<Calculator.DisplayIngredient> shoppingList) {}
}
