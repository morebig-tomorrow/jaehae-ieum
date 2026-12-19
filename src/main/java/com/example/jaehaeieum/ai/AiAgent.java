package com.example.jaehaeieum.ai;

/**
 * AI Service의 논리 역할과 호출 경로. ARCHITECTURE.md의 AI Service 계약을 따른다.
 */
public enum AiAgent {
    PHOTO_CHECK("/ai/photo-check"),
    REVIEW("/ai/review"),
    TEMPORAL("/ai/temporal"),
    PLAN("/ai/plan"),
    DOCUMENT("/ai/document"),
    MONITOR("/ai/monitor");

    private final String path;

    AiAgent(String path) {
        this.path = path;
    }

    public String path() {
        return path;
    }
}
