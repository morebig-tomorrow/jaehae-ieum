package com.example.jaehaeieum.observation.dto;

import java.time.LocalDate;
import java.util.List;

import com.example.jaehaeieum.analysis.dto.AnalysisResponse;
import com.example.jaehaeieum.report.dto.ReportResponse;

/**
 * 한 사건의 시간순 이력. 최초 신고(INITIAL)와 추가 관찰(FOLLOW_UP)을 구분해 보여준다.
 * 보완 요청 이력은 Backend B의 supplement 모듈이 생기면 더한다.
 *
 * @param today 시연 시계 기준 오늘. 재관찰 일정 상태 계산에 쓴다
 */
public record TimelineResponse(ReportResponse report, LocalDate today, List<Entry> entries,
        List<CheckpointResponse> checkpoints) {

    /** 관찰 하나와 그 관찰에 대한 AI 분석들 */
    public record Entry(ObservationResponse observation, List<AnalysisResponse> analyses) {
    }
}
