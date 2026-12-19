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
 * @param nextAction    AI가 권한 다음 단계. 예: RETAKE_PHOTOS, REQUEST_MORE_EVIDENCE. 안내일 뿐 제출을 막지 않는다
 * @param comparedObservationIds 과거 시점 비교 기록에서 비교에 쓴 이전 관찰
 */
public record AnalysisResponse(Long id, Long reportId, Long observationId, AiAgent agentType, AnalysisStatus status,
        AiSource source, String nextAction, JsonNode result, String errorMessage, List<Long> evidenceIds,
        List<Long> comparedObservationIds,
        OffsetDateTime createdAt, OffsetDateTime completedAt) {

    public static AnalysisResponse from(AiAnalysis a, ObjectMapper mapper) {
        JsonNode result = a.getResultJson() == null ? null : mapper.readTree(a.getResultJson());
        return new AnalysisResponse(a.getId(), a.getReportId(), a.getObservationId(), a.getAgentType(), a.getStatus(),
                a.getSource(), a.getNextAction(), result, a.getErrorMessage(), a.getEvidenceIds(),
                a.getComparedObservationIds(),
                DemoClock.toKst(a.getCreatedAt()), DemoClock.toKst(a.getCompletedAt()));
    }
}
