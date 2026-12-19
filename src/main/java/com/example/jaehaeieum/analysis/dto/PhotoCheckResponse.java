package com.example.jaehaeieum.analysis.dto;

/** 신고 전 사진 한 장의 촬영 대상 및 품질 확인 결과. */
public record PhotoCheckResponse(Status status, String message) {

    public enum Status {
        SUITABLE,
        RETAKE,
        UNAVAILABLE
    }
}
