package com.example.jaehaeieum.allocation;

@FunctionalInterface
public interface AllocationPlanLookup {

    int estimatedMinutes(Long reportId);
}
