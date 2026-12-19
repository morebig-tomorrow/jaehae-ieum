package com.example.jaehaeieum.evidence;

import java.time.OffsetDateTime;

import com.example.jaehaeieum.global.clock.DemoClock;

/**
 * @param url 화면에서 사진을 보여줄 주소. storageKey로 조회할 때 만든다.
 */
public record EvidenceResponse(Long id, Long observationId, String url, String originalFilename, String contentType,
        OffsetDateTime capturedAt, OffsetDateTime uploadedAt, EvidenceSource source, PhotoSubject subject, Integer damageItemNo) {

    public static EvidenceResponse from(Evidence e) {
        return new EvidenceResponse(e.getId(), e.getObservationId(), "/api/evidences/" + e.getId() + "/content",
                e.getOriginalFilename(), e.getContentType(), DemoClock.toKst(e.getCapturedAt()),
                DemoClock.toKst(e.getUploadedAt()), e.getSource(), e.getSubject(), e.getDamageItemNo());
    }
}
