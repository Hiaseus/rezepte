package de.wochenplan.domain;

import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "recipes")
public class Recipe {
    @Id public String id;
    @Version public long version;
    public String name;
    public String portions;
    @Column(columnDefinition = "text") public String instructions;
    @Column(name = "source_url", length = 2048) public String sourceUrl;
    @Column(name = "source_note", columnDefinition = "text") public String sourceNote;
    @ElementCollection
    @CollectionTable(name = "recipe_ingredients", joinColumns = @JoinColumn(name = "recipe_id"))
    @OrderColumn(name = "position")
    public List<Ingredient> ingredients = new ArrayList<>();

    @Embeddable
    public static class Ingredient {
        public String name;
        public String amount;
        public String unit;
        public Ingredient() {}
        public Ingredient(String name, String amount, String unit) {
            this.name = name; this.amount = amount; this.unit = unit;
        }
    }
}
