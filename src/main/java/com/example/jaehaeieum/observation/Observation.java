package com.example.jaehaeieum.observation;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.example.jaehaeieum.global.persistence.StringListConverter;

/**
 * 한 시점의 피해 관찰. observedAt(관찰·촬영 시점)과 submittedAt(제출 시각)을 따로 둔다.
 * estimatedDamageAreaM2는 농민 추정값이며 현장 측정값이나 공식 판정과 섞지 않는다.
 */
@Entity
@Table(name = "observation")
public class Observation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long reportId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ObservationType observationType;

    private OffsetDateTime observedAt;

    /** 최초 관찰은 신고 확정 때, 추가 관찰은 등록 때 채운다. */
    private OffsetDateTime submittedAt;

    @Column(length = 2000)
    private String description;

    /** 농민이 고른 증상. 예: 낙과, 변색 */
    @Convert(converter = StringListConverter.class)
    @Column(nullable = false, length = 1000)
    private List<String> symptoms = List.of();

    @Column(precision = 12, scale = 2)
    private BigDecimal estimatedDamageAreaM2;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<ItemEstimate> itemEstimates;

    /** 제출 시점이 재해 사건의 신고 기한을 넘었는지. 제출 때 한 번 기록한다. */
    @Column(nullable = false)
    private boolean afterDeadline;

    @Column(unique = true, length = 100)
    private String idempotencyKey;

    protected Observation() {
    }

    public static Observation initial(Long reportId, OffsetDateTime observedAt, String description, List<String> symptoms) {
        Observation o = new Observation();
        o.reportId = reportId;
        o.observationType = ObservationType.INITIAL;
        o.observedAt = observedAt;
        o.description = description;
        o.symptoms = symptoms == null ? List.of() : List.copyOf(symptoms);
        return o;
    }

    public static Observation followUp(Long reportId, OffsetDateTime observedAt, OffsetDateTime submittedAt,
            String description, List<String> symptoms, BigDecimal estimatedDamageAreaM2, boolean afterDeadline,
            String idempotencyKey) {
        Observation o = new Observation();
        o.reportId = reportId;
        o.observationType = ObservationType.FOLLOW_UP;
        o.observedAt = observedAt;
        o.submittedAt = submittedAt;
        o.description = description;
        o.symptoms = symptoms == null ? List.of() : List.copyOf(symptoms);
        o.estimatedDamageAreaM2 = estimatedDamageAreaM2;
        o.afterDeadline = afterDeadline;
        o.idempotencyKey = idempotencyKey;
        return o;
    }

    /**
     * 최초 관찰은 신고 확정 전까지만 고칠 수 있다. 확정 여부는 Report가 검사한다.
     * 최초 피해 면적은 Report.initialDamageAreaM2 하나에만 둔다.
     */
    public void updateInitialDraft(OffsetDateTime observedAt, String description, List<String> symptoms) {
        if (observedAt != null) this.observedAt = observedAt;
        if (description != null) this.description = description;
        if (symptoms != null) this.symptoms = List.copyOf(symptoms);
    }

    public void setItemEstimates(List<ItemEstimate> values) {
        this.itemEstimates = List.copyOf(values);
    }

    public List<ItemEstimate> getItemEstimates() {
        return itemEstimates == null ? List.of() : List.copyOf(itemEstimates);
    }

    public void markSubmitted(OffsetDateTime submittedAt, boolean afterDeadline) {
        this.submittedAt = submittedAt;
        this.afterDeadline = afterDeadline;
    }

    public boolean isInitial() {
        return observationType == ObservationType.INITIAL;
    }

    public Long getId() {
        return id;
    }

    public Long getReportId() {
        return reportId;
    }

    public ObservationType getObservationType() {
        return observationType;
    }

    public OffsetDateTime getObservedAt() {
        return observedAt;
    }

    public OffsetDateTime getSubmittedAt() {
        return submittedAt;
    }

    public String getDescription() {
        return description;
    }

    public List<String> getSymptoms() {
        return symptoms;
    }

    public BigDecimal getEstimatedDamageAreaM2() {
        return estimatedDamageAreaM2;
    }

    public boolean isAfterDeadline() {
        return afterDeadline;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }
}
