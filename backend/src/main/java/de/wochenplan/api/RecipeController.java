package de.wochenplan.api;

import com.fasterxml.jackson.databind.JsonNode;
import de.wochenplan.service.RecipeService;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/recipes")
public class RecipeController {
    private final RecipeService service;
    public RecipeController(RecipeService service) { this.service = service; }
    @GetMapping public List<Views.RecipeView> list() { return service.list(); }
    @GetMapping("/{id}") public Views.RecipeView get(@PathVariable String id) { return service.get(id); }
    @PostMapping public Views.RecipeView create(@RequestBody JsonNode body) {
        return service.create(new Input().recipe(body, false));
    }
    @PutMapping("/{id}") public Views.RecipeView update(@PathVariable String id, @RequestBody JsonNode body) {
        return service.update(id, new Input().recipe(body, true));
    }
}
