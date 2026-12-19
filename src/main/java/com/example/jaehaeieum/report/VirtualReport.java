package com.example.jaehaeieum.report;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** 시연 8단계(조사팀 배치)용 가상 신고 한 건. 실제 농가나 농지가 아니다. */
public record VirtualReport(
        String idempotencyKey,
        Long disasterEventId,
        String farmerId,
        String location,
        double latitude,
        double longitude,
        String region,
        String cropType,
        BigDecimal cultivationAreaM2,
        BigDecimal initialDamageAreaM2,
        OffsetDateTime reportedAt,
        String description,
        List<String> symptoms) {

    public static final String REASON = "시연용 가상 신고라 첨부 사진이 없습니다.";
}
