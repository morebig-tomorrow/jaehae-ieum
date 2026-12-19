package com.example.jaehaeieum.ai;

/** 타임아웃, 응답 오류, 형식 오류를 모두 이 예외로 바꾼다. 호출한 쪽은 분석을 FAILED로 남긴다. */
public class AiCallException extends RuntimeException {

    public AiCallException(String message) {
        super(message);
    }

    public AiCallException(String message, Throwable cause) {
        super(message, cause);
    }
}
