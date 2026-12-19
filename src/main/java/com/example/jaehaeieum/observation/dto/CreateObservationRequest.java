package com.example.jaehaeieum.observation.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import com.example.jaehaeieum.observation.ItemEstimate;

import jakarta.validation.Valid;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 추가 피해 기록. 재해·농지 정보는 기존 사건에서 가져오므로 관찰 날짜, 사진, 증상, 추정 면적만 받는다.
 *
 * @param estimatedDamageAreaM2 농민 추정값. 모르면 비워 둔다
 */
public record CreateObservationRequest(
        @NotNull OffsetDateTime observedAt,
        @Size(max = 2000) String description,
        @Size(max = 20) List<@Size(max = 50) String> symptoms,
        @PositiveOrZero BigDecimal estimatedDamageAreaM2,
        List<Long> evidenceIds,
        @Size(max = 10) List<@NotNull @Valid ItemEstimate> itemEstimates) {
}
