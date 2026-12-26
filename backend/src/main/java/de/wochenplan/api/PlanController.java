package de.wochenplan.api;

import com.fasterxml.jackson.databind.JsonNode;
import de.wochenplan.service.PlanService;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/plans")
public class PlanController {
    private final PlanService service;
    public PlanController(PlanService service) { this.service = service; }
    @GetMapping public List<Views.PlanSummary> list() { return service.list(); }
    @GetMapping("/{id}") public Views.PlanView get(@PathVariable String id) { return service.get(id); }
    @PostMapping public Views.PlanView create(@RequestBody JsonNode body) {
        return service.create(new Input().plan(body, false));
    }
    @PutMapping("/{id}") public Views.PlanView update(@PathVariable String id, @RequestBody JsonNode body) {
        return service.update(id, new Input().plan(body, true));
    }
}
