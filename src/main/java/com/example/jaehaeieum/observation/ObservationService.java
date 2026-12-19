package com.example.jaehaeieum.observation;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.jaehaeieum.disaster.DisasterEvent;
import com.example.jaehaeieum.disaster.DisasterEventService;
import com.example.jaehaeieum.evidence.EvidenceService;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.report.DamageItem;
import com.example.jaehaeieum.report.Report;
import com.example.jaehaeieum.report.ReportRepository;
import com.example.jaehaeieum.report.ReportRules;

@Service
@Transactional(readOnly = true)
public class ObservationService {

    /** 감귤 우박 기준 기본 재관찰 일정. 신고 확정일이 1일 차다 (open-decisions.md 2번). */
    static final List<DefaultCheckpoint> DEFAULT_CHECKPOINTS = List.of(
            new DefaultCheckpoint(3, "기존 과실 상태 확인"),
            new DefaultCheckpoint(5, "동일 농지 전경, 추가 증상 확인"));

    private final ObservationRepository repository;
    private final MonitoringCheckpointRepository checkpoints;
    private final ReportRepository reports;
    private final DisasterEventService disasterEventService;
    private final EvidenceService evidenceService;
    private final DemoClock clock;
    private final ApplicationEventPublisher events;

    public ObservationService(ObservationRepository repository, MonitoringCheckpointRepository checkpoints,
            ReportRepository reports, DisasterEventService disasterEventService, EvidenceService evidenceService,
            DemoClock clock, ApplicationEventPublisher events) {
        this.repository = repository;
        this.checkpoints = checkpoints;
        this.reports = reports;
        this.disasterEventService = disasterEventService;
        this.evidenceService = evidenceService;
        this.clock = clock;
        this.events = events;
    }

    @Transactional
    public Observation createInitial(Long reportId, OffsetDateTime observedAt, String description, List<String> symptoms) {
        validateObservedAt(observedAt);
        return repository.save(Observation.initial(reportId, observedAt, description, symptoms));
    }

    public Observation getInitial(Long reportId) {
        return repository.findFirstByReportIdAndObservationType(reportId, ObservationType.INITIAL)
                .orElseThrow(() -> ApiException.notFound("최초 관찰", reportId));
    }

    public Observation get(Long id) {
        return repository.findById(id).orElseThrow(() -> ApiException.notFound("관찰", id));
    }

    public List<Observation> findByReport(Long reportId) {
        return repository.findByReportIdOrderByObservedAtAscIdAsc(reportId);
    }

    public List<MonitoringCheckpoint> findCheckpoints(Long reportId) {
        return checkpoints.findByReportIdOrderByDayNumberAsc(reportId);
    }

    /** 최초 신고 확정 때 기본 재관찰 일정을 등록한다. 실제 알림은 보내지 않는다. */
    @Transactional
    public List<MonitoringCheckpoint> scheduleDefaultCheckpoints(Long reportId, LocalDate firstDay) {
        return checkpoints.saveAll(DEFAULT_CHECKPOINTS.stream()
                .map(d -> new MonitoringCheckpoint(reportId, d.dayNumber(), firstDay.plusDays(d.dayNumber() - 1L), d.tasks()))
                .toList());
    }

    /**
     * 확정된 신고에 추가 관찰을 붙인다. 신고 원본은 건드리지 않는다.
     * 신고 기한이 지났어도 저장하고 afterDeadline으로 표시한다.
     */
    @Transactional
    public Observation addFollowUp(Long reportId, OffsetDateTime observedAt, String description, List<String> symptoms,
            java.math.BigDecimal estimatedDamageAreaM2, List<Long> evidenceIds, String idempotencyKey, List<ItemEstimate> itemEstimates) {
        if (idempotencyKey != null) {
            var existing = repository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                if (!existing.get().getReportId().equals(reportId)) {
                    throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED", "다른 신고에 이미 쓴 Idempotency-Key입니다.");
                }
                return existing.get();
            }
        }
        Report report = reports.findById(reportId).orElseThrow(() -> ApiException.notFound("신고", reportId));
        if (report.isDraft()) {
            throw ApiException.conflict("REPORT_NOT_SUBMITTED", "최초 신고를 확정한 뒤에 추가 관찰을 기록할 수 있습니다.");
        }
        validateObservedAt(observedAt);
        ReportRules.validateAreas(report.getCultivationAreaM2(), estimatedDamageAreaM2);

        var items = report.getDamageItems().stream()
                .collect(java.util.stream.Collectors.toMap(DamageItem::itemNo, item -> item));
        var itemNos = items.keySet();
        if (itemEstimates != null) {
            var seen = new java.util.HashSet<Integer>();
            for (ItemEstimate estimate : itemEstimates) {
                if (!items.containsKey(estimate.itemNo()) || !seen.add(estimate.itemNo())) {
                    throw ApiException.badRequest("INVALID_ITEM_ESTIMATE", "신고에 있는 피해 항목마다 물량을 한 번만 입력해 주세요.");
                }
                DamageItem item = items.get(estimate.itemNo());
                ReportRules.validateAreas(item.totalAreaM2(), estimate.reportedQuantity().squareMetres());
            }
        }

        OffsetDateTime now = clock.now();
        DisasterEvent disaster = disasterEventService.get(report.getDisasterEventId());
        var legacyArea = estimatedDamageAreaM2;
        if (itemEstimates != null && !itemEstimates.isEmpty()) {
            legacyArea = itemNos.size() == 1 ? itemEstimates.getFirst().reportedQuantity().squareMetres() : null;
        }
        Observation saved = repository.save(Observation.followUp(reportId, observedAt, now, description, symptoms,
                legacyArea, disaster.isPastDeadline(now), idempotencyKey));
        if (itemEstimates != null) saved.setItemEstimates(itemEstimates);
        evidenceService.attach(evidenceIds, saved.getId());
        evidenceService.validateDamageItems(saved.getId(), itemNos);
        fulfillCheckpoint(reportId, saved);
        events.publishEvent(new ObservationRecordedEvent(reportId, saved.getId(), saved.isAfterDeadline()));
        return saved;
    }

    /** 관찰 날짜까지 도래한 일정 중 가장 늦은 미기록 일정에 이 관찰을 연결한다. */
    private void fulfillCheckpoint(Long reportId, Observation observation) {
        LocalDate observedOn = DemoClock.toKst(observation.getObservedAt()).toLocalDate();
        checkpoints.findByReportIdOrderByDayNumberAsc(reportId).stream()
                .filter(c -> c.getObservationId() == null && !c.getDueDate().isAfter(observedOn))
                .max(Comparator.comparingInt(MonitoringCheckpoint::getDayNumber))
                .ifPresent(c -> c.fulfill(observation.getId()));
    }

    private void validateObservedAt(OffsetDateTime observedAt) {
        if (observedAt != null && observedAt.isAfter(clock.now())) {
            throw ApiException.badRequest("FUTURE_OBSERVED_AT", "관찰 시각이 현재(시연 시계 기준)보다 늦습니다.");
        }
    }

    record DefaultCheckpoint(int dayNumber, String tasks) {
    }
}
