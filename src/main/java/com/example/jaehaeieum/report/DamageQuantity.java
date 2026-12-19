package com.example.jaehaeieum.report;

import java.math.BigDecimal;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record DamageQuantity(@PositiveOrZero BigDecimal value, @Size(max = 30) String unit) {

    @AssertTrue(message = "피해물량을 입력하면 단위가 필요합니다.")
    public boolean hasUnitForValue() {
        return value == null || unit != null && !unit.isBlank();
    }

    public static DamageQuantity squareMetres(BigDecimal value) {
        return value == null ? null : new DamageQuantity(value, "㎡");
    }

    public BigDecimal squareMetres() {
        return "㎡".equals(unit) ? value : null;
    }
}
