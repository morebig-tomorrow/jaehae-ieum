package com.example.jaehaeieum.allocation;

import java.util.List;
import java.util.Set;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class AllocationController {

    private final AllocationService service;

    AllocationController(AllocationService service) {
        this.service = service;
    }

    @GetMapping("/teams")
    public List<Team.Summary> teams() {
        return service.teams();
    }

    @PostMapping("/allocations")
    @ResponseStatus(HttpStatus.CREATED)
    public Allocation.Summary propose(@Valid @RequestBody(required = false) CreateAllocation request,
            @RequestHeader(name = "Idempotency-Key", required = false) @Size(max = 255) String key) {
        Set<Long> urgent = request == null || request.urgentReportIds() == null ? Set.of() : request.urgentReportIds();
        return service.propose(urgent, key);
    }

    @GetMapping("/allocations/{id}")
    public Allocation.Summary get(@PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping("/allocations/{id}/confirm")
    public Allocation.Summary confirm(@PathVariable Long id) {
        return service.confirm(id);
    }

    record CreateAllocation(Set<@NotNull @Positive Long> urgentReportIds) {
    }
}
