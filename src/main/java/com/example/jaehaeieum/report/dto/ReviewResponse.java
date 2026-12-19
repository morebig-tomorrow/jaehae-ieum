package com.example.jaehaeieum.report.dto;

import java.util.List;

import com.example.jaehaeieum.analysis.dto.AnalysisResponse;

/**
 * 신고 검토 결과. missingFields는 백엔드 코드 검사, analysis는 사진에 대한 AI 검토다.
 * AI가 실패해도 analysis.status가 FAILED로 오고 신고 저장과 제출은 계속할 수 있다.
 */
public record ReviewResponse(List<String> missingFields, AnalysisResponse analysis) {
}
