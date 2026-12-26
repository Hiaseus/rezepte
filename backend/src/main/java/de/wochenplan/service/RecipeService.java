package de.wochenplan.service;

import de.wochenplan.api.*;
import de.wochenplan.domain.Recipe;
import jakarta.persistence.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;

@Service
public class RecipeService {
    @PersistenceContext private EntityManager em;

    @Transactional(readOnly = true)
    public List<Views.RecipeView> list() {
        return em.createQuery("select r from Recipe r order by r.id", Recipe.class)
                .getResultList().stream().map(Views.RecipeView::of).toList();
    }

    @Transactional(readOnly = true)
    public Views.RecipeView get(String id) {
        Recipe recipe = em.find(Recipe.class, id);
        if (recipe == null) throw ApiException.missing();
        return Views.RecipeView.of(recipe);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Views.RecipeView create(Input.RecipeData input) {
        Recipe recipe = new Recipe();
        recipe.id = UUID.randomUUID().toString();
        apply(recipe, input);
        em.persist(recipe);
        em.flush();
        return Views.RecipeView.of(recipe);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Views.RecipeView update(String id, Input.RecipeData input) {
        // Assignments take the same lock, keeping write responses consistent.
        Recipe recipe = em.find(Recipe.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (recipe == null) throw ApiException.missing();
        if (input.version() == null || recipe.version != input.version())
            throw ApiException.conflict("Das Rezept wurde inzwischen geändert. Bitte neu laden.");
        apply(recipe, input);
        // Force increment also for ingredient-only or identical PUTs; the complete aggregate owns a version.
        em.lock(recipe, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        em.flush();
        return Views.RecipeView.of(recipe);
    }

    private void apply(Recipe recipe, Input.RecipeData input) {
        recipe.name = input.name(); recipe.portions = input.portions();
        recipe.instructions = input.instructions();
        recipe.sourceUrl = input.sourceUrl(); recipe.sourceNote = input.sourceNote();
        recipe.ingredients.clear(); recipe.ingredients.addAll(input.ingredients());
    }
}
