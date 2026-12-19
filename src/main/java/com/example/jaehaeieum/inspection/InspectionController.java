package com.example.jaehaeieum.inspection;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reports/{id}")
public class InspectionController {
    private final InspectionPlanService plans;
    private final InspectionService inspections;
    private final FruitCountService fruitCounts;

    public InspectionController(InspectionPlanService plans, InspectionService inspections,
            FruitCountService fruitCounts) {
        this.plans = plans;
        this.inspections = inspections;
        this.fruitCounts = fruitCounts;
    }

    @GetMapping("/inspection-plan")
    public InspectionPlanService.Response plan(@PathVariable Long id) {
        return plans.get(id);
    }

    @PostMapping("/inspections/start")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void start(@PathVariable Long id) {
        inspections.start(id);
    }

    @PostMapping("/inspections")
    @ResponseStatus(HttpStatus.CREATED)
    public InspectionService.Response record(@PathVariable Long id, @Valid @RequestBody InspectionService.Request request,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        return inspections.record(id, request, key);
    }

    @PostMapping("/fruit-counts")
    @ResponseStatus(HttpStatus.CREATED)
    public FruitCountService.Response countFruit(@PathVariable Long id,
            @Valid @RequestBody FruitCountService.Request request) {
        return fruitCounts.count(id, request);
    }

    @GetMapping("/fruit-counts")
    public List<FruitCountService.Response> fruitCounts(@PathVariable Long id) {
        return fruitCounts.findAll(id);
    }

    @PatchMapping("/fruit-counts/{countId}")
    public FruitCountService.Response confirmFruitCount(@PathVariable Long id, @PathVariable Long countId,
            @Valid @RequestBody FruitCountService.Confirmation confirmation) {
        return fruitCounts.confirm(id, countId, confirmation);
    }
}
