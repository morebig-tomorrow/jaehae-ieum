package com.example.jaehaeieum.allocation;

import java.util.Optional;

@FunctionalInterface
public interface AllocationPlanLookup {

    Optional<Integer> findEstimatedMinutes(Long reportId);
}
