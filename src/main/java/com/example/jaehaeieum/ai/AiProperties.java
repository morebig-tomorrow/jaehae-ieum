package com.example.jaehaeieum.ai;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param baseUrl AI Service 주소
 * @param timeout 호출 하나의 최대 대기 시간
 */
@ConfigurationProperties("jaehae.ai")
public record AiProperties(String baseUrl, Duration timeout) {

    public Duration timeoutOrDefault() {
        return timeout == null ? Duration.ofSeconds(100) : timeout;
    }
}
