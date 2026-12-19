package com.example.jaehaeieum.observation;

import com.example.jaehaeieum.report.DamageQuantity;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ItemEstimate(@Min(1) @Max(10) int itemNo, @NotNull @Valid DamageQuantity reportedQuantity) {
}
