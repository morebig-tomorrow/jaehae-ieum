package com.example.jaehaeieum.analysis;

import java.time.OffsetDateTime;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.example.jaehaeieum.ai.AiAgent;
import com.example.jaehaeieum.ai.AiSource;

/**
 * AI 분석 이력. 어떤 증거로, 어떤 관찰과 비교해, 언제 만든 결과인지 함께 남긴다.
 * dedupKey는 같은 입력의 분석이 진행 중이거나 끝났을 때만 채워져 중복 실행을 막는다. 실패하면 비워 재시도를 허용한다.
 */
@Entity
@Table(name = "ai_analysis")
public class AiAnalysis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long reportId;

    private Long observationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AiAgent agentType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AnalysisStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AiSource source;

    /** AI가 권한 다음 단계 (AI 계약 v0.2의 next_action). 실패하면 null */
    @Column(length = 40)
    private String nextAction;

    /** AI가 돌려준 result 객체(JSON 문자열) */
    @Column(columnDefinition = "text")
    private String resultJson;

    @Column(columnDefinition = "text")
    private String errorMessage;

    @Convert(converter = LongListConverter.class)
    @Column(nullable = false, length = 1000)
    private List<Long> evidenceIds;

    /** 시점 비교 때 비교에 쓴 이전 관찰들 */
    @Convert(converter = LongListConverter.class)
    @Column(nullable = false, length = 1000)
    private List<Long> comparedObservationIds;

    @Column(unique = true, length = 300)
    private String dedupKey;

    @Column(nullable = false)
    private OffsetDateTime createdAt;

    private OffsetDateTime completedAt;

    protected AiAnalysis() {
    }

    public AiAnalysis(Long reportId, Long observationId, AiAgent agentType, AiSource source, List<Long> evidenceIds,
            List<Long> comparedObservationIds, String dedupKey, OffsetDateTime createdAt) {
        this.reportId = reportId;
        this.observationId = observationId;
        this.agentType = agentType;
        this.source = source;
        this.evidenceIds = List.copyOf(evidenceIds);
        this.comparedObservationIds = List.copyOf(comparedObservationIds);
        this.dedupKey = dedupKey;
        this.createdAt = createdAt;
        this.status = AnalysisStatus.PROCESSING;
    }

    public void complete(String resultJson, String nextAction, AiSource source, OffsetDateTime completedAt) {
        this.status = AnalysisStatus.COMPLETED;
        this.resultJson = resultJson;
        this.nextAction = nextAction;
        this.source = source;
        this.completedAt = completedAt;
    }

    /** AI가 실제로 비교에 썼다고 돌려준 관찰로 바꾼다. */
    public void useComparedObservations(List<Long> observationIds) {
        this.comparedObservationIds = List.copyOf(observationIds);
    }

    public void fail(String errorMessage, OffsetDateTime completedAt) {
        this.status = AnalysisStatus.FAILED;
        this.errorMessage = errorMessage;
        this.completedAt = completedAt;
        this.dedupKey = null;
    }

    public Long getId() {
        return id;
    }

    public Long getReportId() {
        return reportId;
    }

    public Long getObservationId() {
        return observationId;
    }

    public AiAgent getAgentType() {
        return agentType;
    }

    public AnalysisStatus getStatus() {
        return status;
    }

    public AiSource getSource() {
        return source;
    }

    public String getResultJson() {
        return resultJson;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public List<Long> getEvidenceIds() {
        return evidenceIds;
    }

    public List<Long> getComparedObservationIds() {
        return comparedObservationIds;
    }

    public String getNextAction() {
        return nextAction;
    }

    public String getDedupKey() {
        return dedupKey;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getCompletedAt() {
        return completedAt;
    }
}
