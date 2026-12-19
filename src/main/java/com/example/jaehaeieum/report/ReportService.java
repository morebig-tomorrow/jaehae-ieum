package com.example.jaehaeieum.report;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.example.jaehaeieum.analysis.AnalysisService;
import com.example.jaehaeieum.disaster.DisasterEvent;
import com.example.jaehaeieum.disaster.DisasterEventService;
import com.example.jaehaeieum.evidence.Evidence;
import com.example.jaehaeieum.evidence.EvidenceService;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.observation.Observation;
import com.example.jaehaeieum.observation.ObservationService;
import com.example.jaehaeieum.observation.dto.ObservationResponse;
import com.example.jaehaeieum.report.dto.CreateReportRequest;
import com.example.jaehaeieum.report.dto.ReportDetailResponse;
import com.example.jaehaeieum.report.dto.ReportResponse;
import com.example.jaehaeieum.report.dto.ReviewResponse;
import com.example.jaehaeieum.report.dto.SubmitReportRequest;
import com.example.jaehaeieum.report.dto.UpdateReportRequest;

@Service
@Transactional(readOnly = true)
public class ReportService {

    static final String NUMBER_PREFIX = "JEJU";

    private final ReportRepository repository;
    private final ObservationService observationService;
    private final EvidenceService evidenceService;
    private final AnalysisService analysisService;
    private final DisasterEventService disasterEventService;
    private final DemoClock clock;
    private final ApplicationEventPublisher events;

    public ReportService(ReportRepository repository, ObservationService observationService,
            EvidenceService evidenceService, AnalysisService analysisService,
            DisasterEventService disasterEventService, DemoClock clock, ApplicationEventPublisher events) {
        this.repository = repository;
        this.observationService = observationService;
        this.evidenceService = evidenceService;
        this.analysisService = analysisService;
        this.disasterEventService = disasterEventService;
        this.clock = clock;
        this.events = events;
    }

    /** 신고 초안과 최초 관찰을 만든다. 같은 Idempotency-Key로 다시 보내면 처음 만든 신고를 돌려준다. */
    @Transactional
    public Report create(CreateReportRequest request, String idempotencyKey) {
        if (idempotencyKey != null) {
            var existing = repository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }
        disasterEventService.get(request.disasterEventId());
        ReportRules.validateAreas(request.cultivationAreaM2(), request.initialDamageAreaM2());
        Report report = new Report(request.disasterEventId(), request.farmerId(), idempotencyKey, clock.now());
        report.updateDraft(request.location(), request.region(), request.cropType(), request.cultivationAreaM2(),
                request.initialDamageAreaM2(), null);
        report.updateCoordinates(request.latitude(), request.longitude());
        if (request.damageItems() != null) report.replaceDamageItems(request.damageItems());
        report = repository.save(report);
        Observation initial = observationService.createInitial(report.getId(), request.observedAt(), request.description(),
                request.symptoms());
        evidenceService.attach(request.evidenceIds(), initial.getId());
        evidenceService.validateDamageItems(initial.getId(), report.getDamageItems().stream().map(DamageItem::itemNo).toList());
        return report;
    }

    public Report get(Long id) {
        return repository.findById(id).orElseThrow(() -> ApiException.notFound("신고", id));
    }

    private Report getLocked(Long id) {
        return repository.findLockedById(id).orElseThrow(() -> ApiException.notFound("신고", id));
    }

    public ReportDetailResponse detail(Long id) {
        Report report = get(id);
        Observation initial = observationService.getInitial(id);
        List<Evidence> evidences = evidenceService.findByObservation(initial.getId());
        return new ReportDetailResponse(ReportResponse.from(report),
                ObservationResponse.from(initial, report.getInitialDamageAreaM2(), evidences),
                analysisService.toResponse(analysisService.findLatestReview(id)),
                report.isDraft() ? ReportRules.missingFields(report, initial) : List.of());
    }

    /** 제출 전 초안만 고칠 수 있다. 확정 후에는 409를 돌려주고 추가 관찰로 기록하게 한다. */
    @Transactional
    public Report update(Long id, UpdateReportRequest request) {
        Report report = getLocked(id);
        report.requireDraft();
        BigDecimalPair areas = new BigDecimalPair(
                request.cultivationAreaM2() != null ? request.cultivationAreaM2() : report.getCultivationAreaM2(),
                request.initialDamageAreaM2() != null ? request.initialDamageAreaM2() : report.getInitialDamageAreaM2());
        ReportRules.validateAreas(areas.cultivation(), areas.damage());
        report.updateDraft(request.location(), request.region(), request.cropType(), request.cultivationAreaM2(),
                request.initialDamageAreaM2(), request.supplementUnavailableReason());
        report.updateCoordinates(request.latitude(), request.longitude());
        if (request.damageItems() != null) report.replaceDamageItems(request.damageItems());
        Observation initial = observationService.getInitial(id);
        if (request.observedAt() != null && request.observedAt().isAfter(clock.now())) {
            throw ApiException.badRequest("FUTURE_OBSERVED_AT", "관찰 시각이 현재(시연 시계 기준)보다 늦습니다.");
        }
        initial.updateInitialDraft(request.observedAt(), request.description(), request.symptoms());
        evidenceService.replace(request.replacedEvidenceIds(), request.evidenceIds(), initial.getId());
        evidenceService.attach(request.evidenceIds(), initial.getId());
        evidenceService.validateDamageItems(initial.getId(), report.getDamageItems().stream().map(DamageItem::itemNo).toList());
        return report;
    }

    /**
     * 신고서와 사진을 검토한다. 필수 입력은 코드로 검사하고 사진은 AI가 본다.
     * AI 호출은 트랜잭션 밖에서 하므로 AI가 실패해도 신고는 그대로 남는다.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ReviewResponse review(Long id) {
        Report report = get(id);
        if (!report.isDraft()) {
            throw ApiException.conflict("REPORT_ALREADY_SUBMITTED", "확정된 신고는 다시 검토하지 않습니다. 추가 피해는 추가 관찰로 기록해 주세요.");
        }
        Observation initial = observationService.getInitial(id);
        List<Evidence> evidences = evidenceService.findByObservation(initial.getId());
        DisasterEvent disaster = disasterEventService.get(report.getDisasterEventId());
        var analysis = analysisService.review(report, initial, evidences, disaster);
        return new ReviewResponse(ReportRules.missingFields(report, initial), analysisService.toResponse(analysis));
    }

    /**
     * 최초 신고를 확정한다. 원본과 초기 사진을 고정하고, 업무 번호와 기본 재관찰 일정(3일 차, 5일 차)을 만든다.
     * 이미 확정된 신고에 다시 부르면 아무것도 바꾸지 않고 현재 상태를 돌려준다.
     */
    @Transactional
    public Report submit(Long id, SubmitReportRequest request) {
        Report report = getLocked(id);
        if (!report.isDraft()) {
            return report;
        }
        String reason = request == null ? null : request.supplementUnavailableReason();
        if (reason != null && !reason.isBlank()) {
            report.updateDraft(null, null, null, null, null, reason);
        }
        Observation initial = observationService.getInitial(id);
        List<String> missing = ReportRules.missingFields(report, initial);
        if (!missing.isEmpty()) {
            throw ApiException.badRequest("MISSING_FIELDS", "필수 입력이 비어 있습니다: " + String.join(", ", missing));
        }
        boolean hasEvidence = !evidenceService.findByObservation(initial.getId()).isEmpty();
        String savedReason = report.getSupplementUnavailableReason();
        if (!hasEvidence && (savedReason == null || savedReason.isBlank())) {
            throw ApiException.badRequest("EVIDENCE_OR_REASON_REQUIRED",
                    "사진이 없으면 보완 불가 사유를 적어야 제출할 수 있습니다.");
        }
        OffsetDateTime now = clock.now();
        DisasterEvent disaster = disasterEventService.get(report.getDisasterEventId());
        report.submit(nextReportNumber(now), now);
        initial.markSubmitted(now, disaster.isPastDeadline(now));
        observationService.scheduleDefaultCheckpoints(report.getId(), now.toLocalDate());
        repository.flush();
        events.publishEvent(new ReportSubmittedEvent(report.getId(), report.getReportNumber()));
        return report;
    }

    /**
     * Backend B가 배정, 현장조사, 담당자 확인 때 부르는 상태 전이. 정해진 순서로만 움직인다.
     */
    @Transactional
    public Report changeStatus(Long id, ReportStatus target) {
        Report report = get(id);
        if (target == ReportStatus.SUBMITTED) {
            throw ApiException.conflict("INVALID_STATUS_TRANSITION", "최초 신고 확정은 submit API로만 합니다.");
        }
        report.moveTo(target);
        return report;
    }

    /** Backend B의 관리자 신고 목록용 공개 조회. status가 null이면 전체를 최신순으로 준다. */
    public List<ReportResponse> findSummaries(ReportStatus status) {
        List<Report> found = status == null ? repository.findAllByOrderByIdDesc()
                : repository.findByStatusOrderByIdDesc(status);
        return found.stream().map(ReportResponse::from).toList();
    }

    /** 농민 화면의 내 신고 목록. 초안을 포함해 최신순으로 준다. */
    public List<ReportResponse> findByFarmer(String farmerId) {
        return repository.findByFarmerIdOrderByIdDesc(farmerId).stream().map(ReportResponse::from).toList();
    }

    /**
     * 시연용 가상 신고를 확정 상태로 넣는다. 사진이 없으므로 보완 불가 사유를 남긴다.
     * 업무 번호는 2번부터 비어 있는 번호를 써서 시연 농민의 첫 신고가 JEJU-2026-0001을 받게 둔다.
     * 확정 이벤트를 내지 않으므로 AI 조사 계획을 만들지 않고, 배치는 기본 예상 시간에 면적별 추가 시간을 더해 계산된다.
     * 같은 Idempotency-Key로 다시 부르면 처음 만든 신고를 돌려준다.
     */
    @Transactional
    public Report seedVirtual(VirtualReport seed) {
        var existing = repository.findByIdempotencyKey(seed.idempotencyKey());
        if (existing.isPresent()) {
            existing.get().fillVirtualCoordinates(seed.latitude(), seed.longitude());
            return existing.get();
        }
        disasterEventService.get(seed.disasterEventId());
        ReportRules.validateAreas(seed.cultivationAreaM2(), seed.initialDamageAreaM2());
        Report report = new Report(seed.disasterEventId(), seed.farmerId(), seed.idempotencyKey(), seed.reportedAt());
        report.updateDraft(seed.location(), seed.region(), seed.cropType(), seed.cultivationAreaM2(),
                seed.initialDamageAreaM2(), VirtualReport.REASON);
        report.updateCoordinates(seed.latitude(), seed.longitude());
        report = repository.save(report);
        Observation initial = observationService.createInitial(report.getId(), seed.reportedAt(), seed.description(),
                seed.symptoms());
        report.submit(nextReportNumber(seed.reportedAt(), 2), seed.reportedAt());
        initial.markSubmitted(seed.reportedAt(), false);
        return report;
    }

    private String nextReportNumber(OffsetDateTime now) {
        return nextReportNumber(now, 1);
    }

    /** start부터 아직 쓰지 않은 가장 작은 업무 번호. 가상 신고가 미리 차지한 번호는 건너뛴다. */
    private String nextReportNumber(OffsetDateTime now, long start) {
        String prefix = "%s-%d-".formatted(NUMBER_PREFIX, now.getYear());
        long next = start;
        while (repository.existsByReportNumber(prefix + "%04d".formatted(next))) {
            next++;
        }
        return prefix + "%04d".formatted(next);
    }

    private record BigDecimalPair(java.math.BigDecimal cultivation, java.math.BigDecimal damage) {
    }
}
