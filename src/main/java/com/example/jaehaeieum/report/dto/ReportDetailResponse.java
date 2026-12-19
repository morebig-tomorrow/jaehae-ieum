package com.example.jaehaeieum.report.dto;

import java.util.List;

import com.example.jaehaeieum.analysis.dto.AnalysisResponse;
import com.example.jaehaeieum.observation.dto.ObservationResponse;

/**
 * 신고 상세. 최초 관찰과 사진, 가장 최근 AI 검토 결과를 함께 준다.
 * missingFields는 지금 상태에서 제출하려면 채워야 하는 필드다.
 */
public record ReportDetailResponse(ReportResponse report, ObservationResponse initialObservation,
        AnalysisResponse latestReview, List<String> missingFields) {
}
