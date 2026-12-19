package com.example.jaehaeieum.evidence;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.example.jaehaeieum.global.ApiException;

/**
 * 증거 사진. 업로드 직후에는 어느 관찰에도 붙지 않고, 신고 작성이나 추가 관찰 때 연결된다.
 * 한 번 연결된 사진은 다른 관찰로 옮기지 않는다. 초안에서 새 사진으로 대체해도 파일과 기록은 남긴다.
 */
@Entity
@Table(name = "evidence")
public class Evidence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long observationId;

    /** 저장소 안의 위치. 화면용 URL은 조회할 때 만든다. */
    @Column(nullable = false, unique = true, length = 300)
    private String storageKey;

    @Column(length = 300)
    private String originalFilename;

    @Column(length = 100)
    private String contentType;

    private long sizeBytes;

    /** 촬영 시각. 모르면 null로 둔다. */
    private OffsetDateTime capturedAt;

    @Column(nullable = false)
    private OffsetDateTime uploadedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EvidenceSource source;

    /** 촬영 대상. 모르면 UNKNOWN */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PhotoSubject subject;

    @Column(unique = true, length = 100)
    private String idempotencyKey;

    protected Evidence() {
    }

    public Evidence(String storageKey, String originalFilename, String contentType, long sizeBytes,
            OffsetDateTime capturedAt, OffsetDateTime uploadedAt, EvidenceSource source, PhotoSubject subject,
            String idempotencyKey) {
        this.storageKey = storageKey;
        this.originalFilename = originalFilename;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.capturedAt = capturedAt;
        this.uploadedAt = uploadedAt;
        this.source = source;
        this.subject = subject == null ? PhotoSubject.UNKNOWN : subject;
        this.idempotencyKey = idempotencyKey;
    }

    public void attachTo(Long observationId) {
        if (this.observationId != null && !this.observationId.equals(observationId)) {
            throw ApiException.conflict("EVIDENCE_ALREADY_ATTACHED", "이미 다른 관찰에 연결된 사진입니다: " + id);
        }
        if (replacedAt != null) {
            throw ApiException.conflict("EVIDENCE_REPLACED", "이미 다른 사진으로 대체된 사진입니다. 새로 올려 주세요: " + id);
        }
        this.observationId = observationId;
    }

    /** 초안에서 새 사진으로 대체한 시각. null이면 관찰의 현재 사진이다. */
    private OffsetDateTime replacedAt;

    void markReplaced(OffsetDateTime now) {
        this.replacedAt = now;
    }

    public OffsetDateTime getReplacedAt() {
        return replacedAt;
    }

    private Integer damageItemNo;

    public Integer getDamageItemNo() {
        return damageItemNo;
    }

    void setDamageItemNo(Integer damageItemNo) {
        this.damageItemNo = damageItemNo;
    }

    public Long getId() {
        return id;
    }

    public Long getObservationId() {
        return observationId;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public OffsetDateTime getCapturedAt() {
        return capturedAt;
    }

    public OffsetDateTime getUploadedAt() {
        return uploadedAt;
    }

    public EvidenceSource getSource() {
        return source;
    }

    public PhotoSubject getSubject() {
        return subject;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }
}
