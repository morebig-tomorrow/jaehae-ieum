package com.example.jaehaeieum.analysis.dto;

import java.time.OffsetDateTime;
import java.util.List;

import com.example.jaehaeieum.ai.AiAgent;
import com.example.jaehaeieum.ai.AiSource;
import com.example.jaehaeieum.analysis.AiAnalysis;
import com.example.jaehaeieum.analysis.AnalysisStatus;
import com.example.jaehaeieum.global.clock.DemoClock;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * @param source        MOCK이면 화면에 Mock 결과임을 표시한다
 * @param result        AI가 돌려준 result 객체. 필드는 ARCHITECTURE.md의 AI Service 계약을 따른다
 * @param evidenceIds   이 분석에 쓴 사진
 * @param comparedObservationId 시점 비교 때 비교 대상이 된 이전 관찰
 */
public record AnalysisResponse(Long id, Long reportId, Long observationId, AiAgent agentType, AnalysisStatus status,
        AiSource source, JsonNode result, String errorMessage, List<Long> evidenceIds, Long comparedObservationId,
        OffsetDateTime createdAt, OffsetDateTime completedAt) {

    public static AnalysisResponse from(AiAnalysis a, ObjectMapper mapper) {
        JsonNode result = a.getResultJson() == null ? null : mapper.readTree(a.getResultJson());
        return new AnalysisResponse(a.getId(), a.getReportId(), a.getObservationId(), a.getAgentType(), a.getStatus(),
                a.getSource(), result, a.getErrorMessage(), a.getEvidenceIds(), a.getComparedObservationId(),
                DemoClock.toKst(a.getCreatedAt()), DemoClock.toKst(a.getCompletedAt()));
    }
}
