package com.example.jaehaeieum.report.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import com.example.jaehaeieum.report.DamageItem;

import jakarta.validation.Valid;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 신고 초안 생성. 재해 사건과 신고인만 필수이고 나머지는 초안 단계에서 비어 있어도 된다.
 * 빠진 값은 AI 검토 응답의 missingFields와 제출 단계에서 알려준다.
 */
public record CreateReportRequest(
        @NotNull Long disasterEventId,
        @NotBlank @Size(max = 100) String farmerId,
        @Size(max = 300) String location,
        @Size(max = 100) String region,
        @Size(max = 100) String cropType,
        @PositiveOrZero BigDecimal cultivationAreaM2,
        @PositiveOrZero BigDecimal initialDamageAreaM2,
        OffsetDateTime observedAt,
        @Size(max = 2000) String description,
        @Size(max = 20) List<@Size(max = 50) String> symptoms,
        List<Long> evidenceIds,
        @Size(max = 10) List<@NotNull @Valid DamageItem> damageItems) {
}
