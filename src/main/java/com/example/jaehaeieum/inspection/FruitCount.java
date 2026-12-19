package com.example.jaehaeieum.inspection;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;

import com.example.jaehaeieum.ai.AiSource;
import com.example.jaehaeieum.analysis.AnalysisStatus;
import jakarta.persistence.*;

/**
 * 표본 나무 한 그루의 낙과·착과 사진 카운트. AI 제안값(suggestion)과 조사자 확정값(confirmed*)을 따로 보존한다.
 * 제안값은 실측값이 아니며, 조사자가 확정한 값만 현장 확인 근거로 쓴다.
 */
@Entity
@Table(name = "fruit_count")
class FruitCount {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false)
    Long reportId;

    Integer damageItemNo;
    int zoneNo;
    int treeNo;

    @Column(length = 50)
    String growthStage;

    @Column(nullable = false)
    Long frontEvidenceId;

    @Column(nullable = false)
    Long backEvidenceId;

    @Column(nullable = false)
    Long groundEvidenceId;

    /** 같은 나무를 같은 사진으로 다시 요청하면 새로 세지 않는다. */
    @Column(nullable = false, unique = true)
    String dedupKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    AnalysisStatus status;

    String nextAction;

    /** AI result 전체. 실패하면 null이다. */
    @Column(columnDefinition = "text")
    String suggestion;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    AiSource source;

    @Column(columnDefinition = "text")
    String errorMessage;

    Integer confirmedFallenCount;
    Integer confirmedAttachedCount;
    OffsetDateTime confirmedAt;

    @Column(nullable = false)
    OffsetDateTime createdAt;

    protected FruitCount() {
    }

    /** 확정한 개수로 계산한 낙과율(%). 과실이 하나도 없으면 null이다. */
    BigDecimal confirmedFallenRate() {
        long total = (long) confirmedFallenCount + confirmedAttachedCount;
        return total == 0 ? null : BigDecimal.valueOf(confirmedFallenCount * 100L)
                .divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
    }
}
