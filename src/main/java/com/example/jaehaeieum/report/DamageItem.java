package com.example.jaehaeieum.report;

import java.math.BigDecimal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record DamageItem(@Min(1) @Max(10) int itemNo, @NotBlank @Size(max = 100) String facilityName,
        @PositiveOrZero BigDecimal totalAreaM2, @Valid DamageQuantity reportedQuantity) {
}
