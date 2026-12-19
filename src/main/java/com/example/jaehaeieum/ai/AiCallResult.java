package com.example.jaehaeieum.ai;

import java.util.List;

import tools.jackson.databind.JsonNode;

/**
 * AI Service 공통 응답 중 백엔드가 쓰는 부분.
 */
public record AiCallResult(JsonNode result, JsonNode nextAction, List<String> errors, AiSource source) {
}
