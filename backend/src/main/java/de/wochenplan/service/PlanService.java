package de.wochenplan.service;

import de.wochenplan.api.*;
import de.wochenplan.calc.Calculator;
import de.wochenplan.domain.*;
import jakarta.persistence.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class PlanService {
    @PersistenceContext private EntityManager em;

    @Transactional(readOnly = true)
    public List<Views.PlanSummary> list() {
        return em.createQuery("select p from WeekPlan p order by p.startDate, p.id", WeekPlan.class)
                .getResultList().stream().map(p -> new Views.PlanSummary(p.id, p.version, p.startDate)).toList();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Views.PlanView get(String id) {
        WeekPlan plan = em.find(WeekPlan.class, id);
        if (plan == null) throw ApiException.missing();
        return view(plan);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Views.PlanView create(Input.PlanData input) {
        lockRecipes(input);
        WeekPlan plan = new WeekPlan();
        plan.id = UUID.randomUUID().toString();
        apply(plan, input);
        em.persist(plan);
        em.flush();
        // Every referenced recipe is locked until the response has been computed.
        return view(plan);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Views.PlanView update(String id, Input.PlanData input) {
        WeekPlan plan = em.find(WeekPlan.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (plan == null) throw ApiException.missing();
        if (input.version() == null || plan.version != input.version())
            throw ApiException.conflict("Der Plan wurde inzwischen geändert. Bitte neu laden.");
        lockRecipes(input);
        apply(plan, input);
        em.lock(plan, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        em.flush();
        return view(plan);
    }

    private void lockRecipes(Input.PlanData input) {
        // Distinct, globally ordered locks avoid cycles when recipes repeat or plans overlap.
        for (String id : input.entries().stream().map(e -> e.recipeId).distinct().sorted().toList()) {
            Recipe recipe = em.find(Recipe.class, id, LockModeType.PESSIMISTIC_WRITE);
            if (recipe == null)
                throw new ApiException(400, "VALIDATION", "Ein ausgewähltes Rezept ist nicht verfügbar.",
                        Map.of("entries", "Bitte nur vorhandene Rezepte auswählen."));
            // Initialize the aggregate while the parent lock prevents any ingredient replacement.
            recipe.ingredients.size();
        }
    }

    private void apply(WeekPlan plan, Input.PlanData input) {
        plan.startDate = input.startDate();
        plan.entries.clear();
        plan.entries.addAll(input.entries());
    }

    private Views.PlanView view(WeekPlan plan) {
        List<WeekPlan.Entry> entries = plan.entries.stream().sorted(Comparator.comparingInt(e -> e.offset)).toList();
        List<Recipe> recipes = entries.stream().map(e -> em.find(Recipe.class, e.recipeId)).toList();
        List<Calculator.Meal> meals = new ArrayList<>();
        for (int n = 0; n < entries.size(); n++) {
            Recipe r = recipes.get(n);
            meals.add(new Calculator.Meal(r.id, r.portions, entries.get(n).personCount,
                    r.ingredients.stream().map(i -> new Calculator.Ingredient(i.name, i.amount, i.unit)).toList()));
        }
        Calculator.Result result = Calculator.calculate(meals);
        List<Views.Day> days = new ArrayList<>();
        for (int n = 0; n < entries.size(); n++) {
            WeekPlan.Entry entry = entries.get(n); Recipe recipe = recipes.get(n);
            days.add(new Views.Day(entry.offset, plan.startDate.plusDays(entry.offset), recipe.id,
                    entry.personCount, recipe.name, recipe.instructions, result.days().get(n)));
        }
        return new Views.PlanView(plan.id, plan.version, plan.startDate, days, result.shoppingList());
    }
}
