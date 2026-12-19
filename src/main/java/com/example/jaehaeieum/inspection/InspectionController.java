package com.example.jaehaeieum.inspection;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reports/{id}")
public class InspectionController {
    private final InspectionPlanService plans;
    private final InspectionService inspections;

    public InspectionController(InspectionPlanService plans, InspectionService inspections) {
        this.plans = plans;
        this.inspections = inspections;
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
}
