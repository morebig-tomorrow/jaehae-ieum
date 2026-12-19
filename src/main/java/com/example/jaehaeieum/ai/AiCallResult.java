package com.example.jaehaeieum.ai;

import java.util.List;

import tools.jackson.databind.JsonNode;

/**
 * AI Service 공통 응답 중 백엔드가 쓰는 부분 (AI 계약 v0.2).
 *
 * @param nextAction AI가 권하는 다음 단계. 계약상 항상 값이 있다
 * @param source     응답의 mode(mock / live)를 옮긴 값
 */
public record AiCallResult(JsonNode result, String nextAction, List<String> errors, AiSource source) {
}
