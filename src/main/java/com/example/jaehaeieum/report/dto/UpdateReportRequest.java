package com.example.jaehaeieum.report.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import com.example.jaehaeieum.report.DamageItem;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 제출 전 초안 수정. null인 필드는 바꾸지 않는다. evidenceIds는 기존 사진에 더해 연결한다.
 * replacedEvidenceIds는 초안에서 뺄 이전 사진이며, 대신할 새 사진을 evidenceIds에 함께 보낸다.
 * latitude와 longitude는 농지 좌표(WGS84)이며 함께 보낸다. 몰라도 된다.
 */
public record UpdateReportRequest(
        @Size(max = 300) String location,
        @Min(-90) @Max(90) Double latitude,
        @Min(-180) @Max(180) Double longitude,
        @Size(max = 100) String region,
        @Size(max = 100) String cropType,
        @PositiveOrZero BigDecimal cultivationAreaM2,
        @PositiveOrZero BigDecimal initialDamageAreaM2,
        OffsetDateTime observedAt,
        @Size(max = 2000) String description,
        @Size(max = 20) List<@Size(max = 50) String> symptoms,
        @Size(max = 1000) String supplementUnavailableReason,
        List<@NotNull Long> evidenceIds,
        List<@NotNull Long> replacedEvidenceIds,
        @Size(max = 10) List<@NotNull @Valid DamageItem> damageItems) {
}
