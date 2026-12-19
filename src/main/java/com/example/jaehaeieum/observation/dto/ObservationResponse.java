package com.example.jaehaeieum.observation.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import com.example.jaehaeieum.evidence.Evidence;
import com.example.jaehaeieum.evidence.EvidenceResponse;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.observation.Observation;
import com.example.jaehaeieum.observation.ItemEstimate;
import com.example.jaehaeieum.observation.ObservationType;

/**
 * @param estimatedDamageAreaM2 농민 추정값. 최초 관찰은 신고의 initialDamageAreaM2를 보여준다.
 */
public record ObservationResponse(Long id, Long reportId, ObservationType observationType, OffsetDateTime observedAt,
        OffsetDateTime submittedAt, String description, List<String> symptoms, BigDecimal estimatedDamageAreaM2,
        boolean afterDeadline,
        List<EvidenceResponse> evidences, List<ItemEstimate> itemEstimates) {

    public static ObservationResponse from(Observation o, BigDecimal estimatedDamageAreaM2, List<Evidence> evidences) {
        return new ObservationResponse(o.getId(), o.getReportId(), o.getObservationType(),
                DemoClock.toKst(o.getObservedAt()), DemoClock.toKst(o.getSubmittedAt()), o.getDescription(),
                o.getSymptoms(), estimatedDamageAreaM2, o.isAfterDeadline(), evidences.stream().map(EvidenceResponse::from).toList(), o.getItemEstimates());
    }
}
