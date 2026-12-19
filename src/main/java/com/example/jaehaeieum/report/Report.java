package com.example.jaehaeieum.report;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.example.jaehaeieum.global.ApiException;

/**
 * 피해 사건. 최초 신고를 확정(SUBMITTED)한 뒤에는 신고 원본 필드를 바꾸지 않는다.
 * 이후 변화는 Observation으로 쌓는다.
 */
@Entity
@Table(name = "report")
public class Report {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 업무 번호. 예: JEJU-2026-0001. 최초 신고 확정 때 붙는다. */
    @Column(unique = true, length = 30)
    private String reportNumber;

    @Column(nullable = false)
    private Long disasterEventId;

    @Column(nullable = false, length = 100)
    private String farmerId;

    /** 농지 주소 */
    @Column(length = 300)
    private String location;

    /** 농지 좌표(WGS84). 조사팀 동선 계산에만 쓰고 AI와 화면 응답에는 보내지 않는다. 모르면 둘 다 null이다. */
    private Double latitude;

    private Double longitude;

    /** 권역(읍면). 조사팀 배치의 권역 제약에 쓴다. */
    @Column(length = 100)
    private String region;

    @Column(length = 100)
    private String cropType;

    @Column(precision = 12, scale = 2)
    private BigDecimal cultivationAreaM2;

    /** 최초 신고 때 농민이 추정한 피해 면적. 확정 후 바꾸지 않는다. */
    @Column(precision = 12, scale = 2)
    private BigDecimal initialDamageAreaM2;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<DamageItem> damageItems;

    /** 최초 신고 확정 시각 */
    private OffsetDateTime reportedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReportStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MonitoringStatus monitoringStatus;

    /** 추가 촬영이 불가능할 때 남기는 보완 불가 사유 */
    @Column(length = 1000)
    private String supplementUnavailableReason;

    @Column(unique = true, length = 100)
    private String idempotencyKey;

    @Column(nullable = false)
    private OffsetDateTime createdAt;

    @Version
    private Long version;

    protected Report() {
    }

    public Report(Long disasterEventId, String farmerId, String idempotencyKey, OffsetDateTime createdAt) {
        this.disasterEventId = disasterEventId;
        this.farmerId = farmerId;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = createdAt;
        this.status = ReportStatus.DRAFT;
        this.monitoringStatus = MonitoringStatus.NOT_STARTED;
    }

    public void updateDraft(String location, String region, String cropType, BigDecimal cultivationAreaM2,
            BigDecimal initialDamageAreaM2, String supplementUnavailableReason) {
        requireDraft();
        if (location != null) {
            // 주소가 바뀌면 이전 주소의 좌표는 쓸 수 없다. 새 좌표가 있으면 이어서 updateCoordinates로 넣는다.
            if (!location.equals(this.location)) {
                latitude = null;
                longitude = null;
            }
            this.location = location;
        }
        if (region != null) this.region = region;
        if (cropType != null) this.cropType = cropType;
        if (cultivationAreaM2 != null) this.cultivationAreaM2 = cultivationAreaM2;
        if (initialDamageAreaM2 != null) this.initialDamageAreaM2 = initialDamageAreaM2;
        if (supplementUnavailableReason != null) this.supplementUnavailableReason = supplementUnavailableReason;
    }

    public void updateCoordinates(Double latitude, Double longitude) {
        requireDraft();
        if (latitude == null && longitude == null) return;
        ReportRules.validateCoordinates(latitude, longitude);
        this.latitude = latitude;
        this.longitude = longitude;
    }

    /** 좌표가 생기기 전에 넣은 시연용 가상 신고에만 쓴다. 이미 있는 좌표는 바꾸지 않는다. */
    void fillVirtualCoordinates(double latitude, double longitude) {
        if (this.latitude == null) {
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    public void replaceDamageItems(List<DamageItem> items) {
        requireDraft();
        ReportRules.validateDamageItems(items);
        this.damageItems = List.copyOf(items);
        DamageItem onlyItem = items.size() == 1 ? items.getFirst() : null;
        this.cropType = items.isEmpty() ? null : items.getFirst().facilityName();
        this.cultivationAreaM2 = onlyItem == null ? null : onlyItem.totalAreaM2();
        this.initialDamageAreaM2 = onlyItem == null || onlyItem.reportedQuantity() == null
                ? null : onlyItem.reportedQuantity().squareMetres();
    }

    public List<DamageItem> getDamageItems() {
        if (damageItems != null) return List.copyOf(damageItems);
        return cropType == null || cropType.isBlank() ? List.of()
                : List.of(new DamageItem(1, cropType, cultivationAreaM2, DamageQuantity.squareMetres(initialDamageAreaM2)));
    }

    public void submit(String reportNumber, OffsetDateTime reportedAt) {
        requireDraft();
        this.reportNumber = reportNumber;
        this.reportedAt = reportedAt;
        this.status = ReportStatus.SUBMITTED;
        this.monitoringStatus = MonitoringStatus.MONITORING;
    }

    public void moveTo(ReportStatus target) {
        if (!status.canMoveTo(target)) {
            throw ApiException.conflict("INVALID_STATUS_TRANSITION", status + "에서 " + target + "(으)로 바꿀 수 없습니다.");
        }
        this.status = target;
    }

    public void requireDraft() {
        if (status != ReportStatus.DRAFT) {
            throw ApiException.conflict("REPORT_ALREADY_SUBMITTED", "확정된 신고 원본은 수정할 수 없습니다. 추가 관찰로 기록해 주세요.");
        }
    }

    public boolean isDraft() {
        return status == ReportStatus.DRAFT;
    }

    public Long getId() {
        return id;
    }

    public String getReportNumber() {
        return reportNumber;
    }

    public Long getDisasterEventId() {
        return disasterEventId;
    }

    public String getFarmerId() {
        return farmerId;
    }

    public String getLocation() {
        return location;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public String getRegion() {
        return region;
    }

    public String getCropType() {
        return cropType;
    }

    public BigDecimal getCultivationAreaM2() {
        return cultivationAreaM2;
    }

    public BigDecimal getInitialDamageAreaM2() {
        return initialDamageAreaM2;
    }

    public OffsetDateTime getReportedAt() {
        return reportedAt;
    }

    public ReportStatus getStatus() {
        return status;
    }

    public MonitoringStatus getMonitoringStatus() {
        return monitoringStatus;
    }

    public String getSupplementUnavailableReason() {
        return supplementUnavailableReason;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public Long getVersion() {
        return version;
    }
}
