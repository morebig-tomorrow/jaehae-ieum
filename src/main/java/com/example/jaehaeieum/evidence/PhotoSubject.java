package com.example.jaehaeieum.evidence;

/**
 * 사진의 촬영 대상. AI 계약의 PhotoSubject와 같은 값이다.
 * AI는 이 대상을 기준으로 사진이 적합한지, 다시 찍어야 하는지 판정한다.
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
