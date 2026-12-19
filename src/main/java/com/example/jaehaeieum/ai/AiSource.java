package com.example.jaehaeieum.ai;

/** 저장된 분석의 출처. 기존 데이터에서 읽는 값도 유지한다. */
public enum AiSource {
    MOCK, // 이전에 저장된 분석 이력에서만 읽는다.
    LIVE
}
