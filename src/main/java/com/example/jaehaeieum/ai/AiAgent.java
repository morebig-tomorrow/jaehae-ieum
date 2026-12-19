package com.example.jaehaeieum.ai;

/**
 * AI Service의 논리 역할과 호출 경로. ARCHITECTURE.md의 AI Service 계약을 따른다.
 */
public enum AiAgent {
    REVIEW("/ai/review"),
    // 기존 분석 이력을 읽기 위한 유형이다.
    TEMPORAL(null),
    PLAN("/ai/plan"),
    DOCUMENT("/ai/document"),
    FRUIT_COUNT("/ai/fruit-count");

    private final String path;

    AiAgent(String path) {
        this.path = path;
    }

    public String path() {
        return path;
    }
}
