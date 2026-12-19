package com.example.jaehaeieum.evidence;

/**
 * 사진의 촬영 대상. AI 계약 v0.2의 PhotoSubject와 같은 값이다.
 * 같은 대상·구역끼리 비교해야 시점 비교 결과를 믿을 수 있다.
 */
public enum PhotoSubject {
    /** 피해 부위 근접 */
    CLOSE_UP,
    /** 나무 전체 */
    WHOLE_TREE,
    /** 농지 전경 */
    FIELD_OVERVIEW,
    /** 피해 구역 */
    DAMAGE_ZONE,
    OTHER,
    UNKNOWN
}
