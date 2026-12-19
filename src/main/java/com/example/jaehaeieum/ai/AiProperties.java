package com.example.jaehaeieum.ai;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param mode    mock이면 고정 응답, http면 AI Service를 호출한다
 * @param baseUrl AI Service 주소
 * @param timeout 호출 하나의 최대 대기 시간
 */
@ConfigurationProperties("jaehae.ai")
public record AiProperties(String mode, String baseUrl, Duration timeout) {

    public boolean isMock() {
        return mode == null || mode.isBlank() || "mock".equalsIgnoreCase(mode);
    }

    public Duration timeoutOrDefault() {
        return timeout == null ? Duration.ofSeconds(100) : timeout;
    }
}
