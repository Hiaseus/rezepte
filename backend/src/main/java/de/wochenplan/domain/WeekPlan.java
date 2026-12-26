package de.wochenplan.domain;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "week_plans")
public class WeekPlan {
    @Id public String id;
    @Version public long version;
    @Column(name = "start_date") public LocalDate startDate;
    @ElementCollection
    @CollectionTable(name = "plan_entries", joinColumns = @JoinColumn(name = "plan_id"))
    public List<Entry> entries = new ArrayList<>();

    @Embeddable
    public static class Entry {
        @Column(name = "day_offset") public int offset;
        @Column(name = "recipe_id") public String recipeId;
        @Column(name = "person_count") public int personCount;
        public Entry() {}
        public Entry(int offset, String recipeId, int personCount) {
            this.offset = offset; this.recipeId = recipeId; this.personCount = personCount;
        }
    }
}
