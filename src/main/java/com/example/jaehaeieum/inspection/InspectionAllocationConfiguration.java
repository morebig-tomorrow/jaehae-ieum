package com.example.jaehaeieum.inspection;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.example.jaehaeieum.allocation.AllocationPlanLookup;

@Configuration(proxyBeanMethods = false)
class InspectionAllocationConfiguration {

    @Bean
    AllocationPlanLookup inspectionAllocationPlanLookup(InspectionPlanService plans) {
        return plans::findEstimatedMinutes;
    }
}
