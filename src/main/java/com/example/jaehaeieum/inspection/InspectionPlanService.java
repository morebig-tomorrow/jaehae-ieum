package com.example.jaehaeieum.inspection;

import java.io.UncheckedIOException;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.example.jaehaeieum.ai.*;
import com.example.jaehaeieum.analysis.AnalysisStatus;
import com.example.jaehaeieum.disaster.DisasterEventService;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.observation.TimelineService;
import com.example.jaehaeieum.observation.dto.TimelineResponse;
import com.example.jaehaeieum.report.ReportSubmittedEvent;
import com.example.jaehaeieum.report.ReportStatus;
import com.example.jaehaeieum.report.dto.ReportResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Service
public class InspectionPlanService {
    private final InspectionPlanRepository plans;
    private final TimelineService timelines;
    private final InspectionService inspections;
    private final DisasterEventService disasters;
    private final InspectionCaseInput inputs;
    private final AiClient ai;
    private final ObjectMapper mapper;
    private final TransactionTemplate writes;

    public InspectionPlanService(InspectionPlanRepository plans, TimelineService timelines,
            InspectionService inspections, DisasterEventService disasters, InspectionCaseInput inputs, AiClient ai, ObjectMapper mapper,
            PlatformTransactionManager transactions) {
        this.plans = plans;
        this.timelines = timelines;
        this.inspections = inspections;
        this.disasters = disasters;
        this.inputs = inputs;
        this.ai = ai;
        this.mapper = mapper;
        this.writes = new TransactionTemplate(transactions);
    }

    public record Response(Long reportId, int estimatedMinutes, boolean changeRequired,
            boolean afterDeadlineEvidence, boolean reviewRequiredAfterInspection, JsonNode plan,
            AiSource source, String analysisError) {
    }

    @TransactionalEventListener
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void onReportSubmitted(ReportSubmittedEvent event) {
        if (!plans.existsById(event.reportId())) {
            refresh(event.reportId());
        }
    }

    public Response get(Long reportId) {
        TimelineResponse timeline = timelines.timeline(reportId);
        return response(plans.findById(reportId)
                .orElseThrow(() -> ApiException.notFound("조사 계획", reportId)), timeline);
    }

    public Optional<Integer> findEstimatedMinutes(Long reportId) {
        return plans.findById(reportId).map(plan -> plan.adjustedMinutes == null
                ? plan.estimatedMinutes : plan.adjustedMinutes);
    }

    @Transactional
    public void adjustEstimatedMinutes(Long reportId, int minutes) {
        if (minutes <= 0) {
            throw ApiException.badRequest("INVALID_DURATION", "예상 조사시간은 0분보다 커야 합니다.");
        }
        plans.findById(reportId).orElseThrow(() -> ApiException.notFound("조사 계획", reportId))
                .adjustedMinutes = minutes;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Response refresh(Long reportId) {
        TimelineResponse timeline = timelines.timeline(reportId);
        if (timeline.report().status() == ReportStatus.DRAFT) {
            throw ApiException.conflict("REPORT_NOT_SUBMITTED", "제출한 신고의 조사 계획을 만들 수 있습니다.");
        }
        long latestObservation = latestObservation(timeline);
        JsonNode result;
        AiSource source = null;
        String error = null;
        try {
            ObjectNode request = inputs.create(timeline, disasters.get(timeline.report().disasterEventId()));
            request.put("waiting_days", Math.max(0, ChronoUnit.DAYS.between(
                    timeline.report().reportedAt().toLocalDate(), timeline.today())));
            request.put("admin_urgent", false);
            var comparisons = request.putArray("temporal_results");
            for (var entry : timeline.entries()) {
                for (var analysis : entry.analyses()) {
                    if (analysis.status() != AnalysisStatus.COMPLETED || analysis.result() == null) {
                        continue;
                    }
                    switch (analysis.agentType()) {
                        case REVIEW -> request.set("review_result", reviewForPlan(analysis.result()));
                        case TEMPORAL -> comparisons.add(analysis.result());
                        default -> { }
                    }
                }
            }
            var call = ai.call(AiAgent.PLAN, request);
            result = call.result();
            Set<String> itemIds = result.path("checklist").valueStream()
                    .map(item -> item.path("item_id").asString("")).collect(Collectors.toSet());
            if (!result.path("checklist").isArray() || itemIds.size() != result.path("checklist").size()
                    || !itemIds.containsAll(Set.of("C-01", "C-02", "C-04"))
                    || !hasMeasurements(result.path("checklist"), timeline.report())) {
                throw new AiCallException("조사 계획의 공통 확인 항목이 누락되었습니다.");
            }
            Set<String> availableEvidence = request.path("observations").valueStream()
                    .flatMap(observation -> observation.path("evidences").valueStream())
                    .map(photo -> photo.path("evidence_id").asString("")).collect(Collectors.toSet());
            if (invalidEvidence(result.path("checklist"), availableEvidence)
                    || invalidEvidence(result.path("priority_reasons"), availableEvidence)) {
                throw new AiCallException("조사 계획에서 신고에 없는 근거를 참조했습니다.");
            }
            minutes(result);
            source = call.source();
        } catch (AiCallException | UncheckedIOException exception) {
            result = manualPlan(timeline.report());
            error = exception.getMessage();
        }
        JsonNode planResult = result;
        AiSource planSource = source;
        String planError = error;
        InspectionPlan plan = writes.execute(status -> {
            InspectionPlan row = plans.findById(reportId).orElseGet(() -> new InspectionPlan(reportId));
            if (row.result == null || row.throughObservationId <= latestObservation) {
                row.throughObservationId = latestObservation;
                row.result = planResult.toString();
                row.estimatedMinutes = minutes(planResult);
                row.source = planSource;
                row.analysisError = planError;
            }
            return plans.save(row);
        });
        return response(plan, timelines.timeline(reportId));
    }

    private Response response(InspectionPlan plan, TimelineResponse timeline) {
        boolean changed = plan.throughObservationId < latestObservation(timeline);
        boolean afterDeadline = timeline.entries().stream().anyMatch(entry -> entry.observation().afterDeadline());
        boolean reviewRequired = inspections.throughObservationId(plan.reportId).stream()
                .anyMatch(id -> id < latestObservation(timeline));
        return new Response(plan.reportId, plan.adjustedMinutes == null ? plan.estimatedMinutes : plan.adjustedMinutes,
                changed, afterDeadline, reviewRequired,
                mapper.readTree(plan.result), plan.source, plan.analysisError);
    }

    private long latestObservation(TimelineResponse timeline) {
        return timeline.entries().stream().mapToLong(entry -> entry.observation().id()).max().orElse(0);
    }

    private JsonNode reviewForPlan(JsonNode review) {
        if (!(review instanceof ObjectNode result) || !result.path("guidance").isArray()) {
            return review;
        }
        ObjectNode compatible = result.deepCopy();
        var guidance = compatible.putArray("guidance");
        for (var item : result.path("guidance")) {
            String target = item.path("target").asString("");
            int itemNo = item.path("damage_item_no").asInt(0);
            if (!target.isBlank() && result.path("missing_evidence").valueStream()
                    .anyMatch(missing -> target.equals(missing.path("type").asString())
                            && itemNo == missing.path("damage_item_no").asInt(0))) {
                guidance.add(item);
            }
        }
        return compatible;
    }

    private boolean invalidEvidence(JsonNode items, Set<String> allowed) {
        return items.valueStream().flatMap(item -> item.path("evidence_ids").valueStream())
                .anyMatch(id -> !allowed.contains(id.asString("")));
    }

    private int minutes(JsonNode result) {
        return switch (result.path("complexity").asString("")) {
            case "LOW" -> 30;
            case "MEDIUM" -> 60;
            case "HIGH" -> 90;
            default -> throw new AiCallException("조사 복잡도 응답을 확인할 수 없습니다.");
        };
    }

    private static String measurementId(int itemNo) {
        return "C-03-%02d".formatted(itemNo);
    }

    private boolean hasMeasurements(JsonNode checklist, ReportResponse report) {
        if (report.damageItems().isEmpty()) {
            return checklist.valueStream().anyMatch(item -> "C-03".equals(item.path("item_id").asString())
                    && "MEASUREMENT".equals(item.path("input_type").asString()));
        }
        return report.damageItems().stream().allMatch(damage -> checklist.valueStream()
                .anyMatch(item -> measurementId(damage.itemNo()).equals(item.path("item_id").asString())
                        && item.path("damage_item_no").asInt() == damage.itemNo()
                        && "MEASUREMENT".equals(item.path("input_type").asString())));
    }

    private ObjectNode manualPlan(ReportResponse report) {
        ObjectNode result = mapper.createObjectNode();
        result.put("history_summary", "담당자가 신고 및 관찰 이력을 확인해야 합니다.");
        result.put("complexity", "MEDIUM");
        result.put("estimated_minutes", 60);
        result.putArray("priority_reasons");
        var checklist = result.putArray("checklist");
        checklist.addObject().put("item_id", "C-01").put("label", "농지·작물 일치").put("input_type", "MATCH");
        checklist.addObject().put("item_id", "C-02").put("label", "재해 관련성").put("input_type", "MATCH");
        if (report.damageItems().isEmpty()) {
            checklist.addObject().put("item_id", "C-03").put("label", "실제 피해물량 측정")
                    .put("input_type", "MEASUREMENT");
        }
        for (var item : report.damageItems()) {
            checklist.addObject().put("item_id", measurementId(item.itemNo()))
                    .put("label", item.facilityName() + " 피해물량 측정")
                    .put("input_type", "MEASUREMENT").put("damage_item_no", item.itemNo());
        }
        checklist.addObject().put("item_id", "C-04").put("label", "현장 사진").put("input_type", "PHOTO");
        return result;
    }
}
