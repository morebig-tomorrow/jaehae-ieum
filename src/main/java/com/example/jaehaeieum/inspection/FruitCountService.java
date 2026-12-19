package com.example.jaehaeieum.inspection;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.example.jaehaeieum.ai.AiAgent;
import com.example.jaehaeieum.ai.AiCallException;
import com.example.jaehaeieum.ai.AiCallResult;
import com.example.jaehaeieum.ai.AiClient;
import com.example.jaehaeieum.ai.AiSource;
import com.example.jaehaeieum.analysis.AnalysisStatus;
import com.example.jaehaeieum.evidence.EvidenceService;
import com.example.jaehaeieum.evidence.EvidenceSource;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.report.DamageItem;
import com.example.jaehaeieum.report.Report;
import com.example.jaehaeieum.report.ReportService;
import com.example.jaehaeieum.report.ReportStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** 표본 나무 사진 세 장(앞·뒤·바닥)의 낙과·착과 수를 AI에 제안받고, 조사자가 확정한 값을 따로 저장한다. */
@Service
public class FruitCountService {

    public record Request(@NotNull @Positive Integer zoneNo, @NotNull @Positive Integer treeNo,
            @Min(1) @Max(10) Integer damageItemNo, @Size(max = 50) String growthStage,
            @NotNull Long frontEvidenceId, @NotNull Long backEvidenceId, @NotNull Long groundEvidenceId) {
        List<Long> evidenceIds() {
            return List.of(frontEvidenceId, backEvidenceId, groundEvidenceId);
        }
    }

    public record Confirmation(@NotNull @PositiveOrZero Integer fallenCount,
            @NotNull @PositiveOrZero Integer attachedCount) {
    }

    public record Confirmed(int fallenCount, int attachedCount, BigDecimal fallenRate, OffsetDateTime confirmedAt) {
    }

    /** @param suggestion AI 제안값. 조사자가 확정하기 전에는 실측값으로 쓰지 않는다 */
    public record Response(Long id, Long reportId, int zoneNo, int treeNo, Integer damageItemNo, String growthStage,
            Long frontEvidenceId, Long backEvidenceId, Long groundEvidenceId, AnalysisStatus status, String nextAction,
            JsonNode suggestion, AiSource source, String errorMessage, Confirmed confirmed, OffsetDateTime createdAt) {
        public List<Long> evidenceIds() {
            return List.of(frontEvidenceId, backEvidenceId, groundEvidenceId);
        }
    }

    private final FruitCountRepository counts;
    private final InspectionRepository inspections;
    private final ReportService reports;
    private final EvidenceService evidence;
    private final AiClient ai;
    private final ObjectMapper mapper;
    private final DemoClock clock;
    private final TransactionTemplate writes;

    public FruitCountService(FruitCountRepository counts, InspectionRepository inspections, ReportService reports,
            EvidenceService evidence, AiClient ai, ObjectMapper mapper, DemoClock clock,
            PlatformTransactionManager transactions) {
        this.counts = counts;
        this.inspections = inspections;
        this.reports = reports;
        this.evidence = evidence;
        this.ai = ai;
        this.mapper = mapper;
        this.clock = clock;
        this.writes = new TransactionTemplate(transactions);
    }

    /** AI가 실패해도 기록은 남고, 조사자는 개수를 직접 넣어 확정할 수 있다. */
    public Response count(Long reportId, Request request) {
        Report report = requireInProgress(reportId);
        DamageItem item = damageItem(report, request.damageItemNo());
        validatePhotos(reportId, request);

        String dedupKey = "r%d:i%s:z%d:t%d:%s".formatted(reportId, request.damageItemNo(), request.zoneNo(),
                request.treeNo(), request.evidenceIds());
        Claim claim;
        try {
            claim = writes.execute(status -> claim(reportId, request, dedupKey));
        } catch (DataIntegrityViolationException concurrentRequest) {
            claim = writes.execute(status -> claim(reportId, request, dedupKey));
        }
        if (!claim.callAi()) {
            return claim.row();
        }

        Long id = claim.row().id();
        try {
            ObjectNode payload = payload(id, report, item, request);
            AiCallResult call = ai.call(AiAgent.FRUIT_COUNT, payload);
            validateResult(call, request.evidenceIds());
            return complete(id, AnalysisStatus.COMPLETED, call.nextAction(), call.result().toString(), call.source(), null);
        } catch (RuntimeException exception) {
            return complete(id, AnalysisStatus.FAILED, "MANUAL_INPUT", null, null, exception.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<Response> findAll(Long reportId) {
        reports.get(reportId);
        return counts.findByReportIdOrderByIdAsc(reportId).stream().map(this::response).toList();
    }

    /** 조사 결과를 등록하기 전까지 고칠 수 있다. AI 제안값은 바꾸지 않는다. */
    @Transactional
    public Response confirm(Long reportId, Long countId, Confirmation confirmation) {
        requireInProgress(reportId);
        FruitCount row = counts.findLockedById(countId).filter(count -> count.reportId.equals(reportId))
                .orElseThrow(() -> ApiException.notFound("과실 카운트", countId));
        if (!confirmation.fallenCount().equals(row.confirmedFallenCount)
                || !confirmation.attachedCount().equals(row.confirmedAttachedCount)) {
            row.confirmedFallenCount = confirmation.fallenCount();
            row.confirmedAttachedCount = confirmation.attachedCount();
            row.confirmedAt = clock.now();
        }
        return response(row);
    }

    /** 조사대장에 쓸 확정값. 같은 나무를 다시 찍어 확정했으면 마지막 기록만 돌려준다. */
    @Transactional(readOnly = true)
    public List<Response> findConfirmed(Long reportId) {
        Map<String, FruitCount> latest = new LinkedHashMap<>();
        for (FruitCount row : counts.findByReportIdOrderByIdAsc(reportId)) {
            if (row.confirmedAt != null) {
                latest.put(row.damageItemNo + ":" + row.zoneNo + ":" + row.treeNo, row);
            }
        }
        return latest.values().stream().map(this::response).toList();
    }

    private record Claim(Response row, boolean callAi) {
    }

    /** AI를 부를 행을 만든다. 같은 요청이 진행 중이거나 끝났으면 그 기록을 돌려주고, 실패했던 요청만 다시 부른다. */
    private Claim claim(Long reportId, Request request, String dedupKey) {
        var existing = counts.findLockedByDedupKey(dedupKey);
        if (existing.isPresent()) {
            FruitCount row = existing.get();
            boolean retry = row.status == AnalysisStatus.FAILED && row.confirmedAt == null;
            if (retry) {
                row.status = AnalysisStatus.PENDING;
                row.nextAction = null;
                row.errorMessage = null;
            }
            return new Claim(response(row), retry);
        }
        FruitCount row = new FruitCount();
        row.reportId = reportId;
        row.damageItemNo = request.damageItemNo();
        row.zoneNo = request.zoneNo();
        row.treeNo = request.treeNo();
        row.growthStage = request.growthStage();
        row.frontEvidenceId = request.frontEvidenceId();
        row.backEvidenceId = request.backEvidenceId();
        row.groundEvidenceId = request.groundEvidenceId();
        row.dedupKey = dedupKey;
        row.status = AnalysisStatus.PENDING;
        row.createdAt = clock.now();
        return new Claim(response(counts.saveAndFlush(row)), true);
    }

    private Response complete(Long id, AnalysisStatus status, String nextAction, String suggestion, AiSource source,
            String errorMessage) {
        return writes.execute(tx -> {
            FruitCount row = counts.findLockedById(id).orElseThrow();
            row.status = status;
            row.nextAction = nextAction;
            row.suggestion = suggestion;
            row.source = source;
            row.errorMessage = errorMessage;
            return response(row);
        });
    }

    private Report requireInProgress(Long reportId) {
        Report report = reports.get(reportId);
        if (report.getStatus() != ReportStatus.IN_PROGRESS) {
            throw ApiException.conflict("INSPECTION_NOT_IN_PROGRESS", "진행 중인 현장조사에서만 과실 수를 기록할 수 있습니다.");
        }
        return report;
    }

    private DamageItem damageItem(Report report, Integer itemNo) {
        if (itemNo == null) {
            return null;
        }
        return report.getDamageItems().stream().filter(item -> item.itemNo() == itemNo).findFirst()
                .orElseThrow(() -> ApiException.badRequest("INVALID_DAMAGE_ITEM", "신고서에 없는 피해 항목입니다."));
    }

    private void validatePhotos(Long reportId, Request request) {
        List<Long> ids = request.evidenceIds();
        if (new HashSet<>(ids).size() != ids.size()) {
            throw ApiException.badRequest("DUPLICATE_EVIDENCE", "앞면, 뒷면, 바닥 사진은 서로 달라야 합니다.");
        }
        for (Long id : ids) {
            var photo = evidence.get(id);
            if (photo.getSource() != EvidenceSource.INSPECTOR || photo.getObservationId() != null
                    || inspections.existsByEvidenceIdsContaining(id)) {
                throw invalidPhoto();
            }
        }
        if (counts.usedByOtherReport(ids, reportId)
                || counts.usedByOtherTree(ids, reportId, request.zoneNo(), request.treeNo())) {
            throw invalidPhoto();
        }
    }

    private static ApiException invalidPhoto() {
        return ApiException.badRequest("INVALID_INSPECTION_EVIDENCE", "이 나무에 쓸 수 없는 현장 사진입니다.");
    }

    private ObjectNode payload(Long id, Report report, DamageItem item, Request request) {
        ObjectNode payload = mapper.createObjectNode();
        payload.put("count_id", id.toString());
        payload.put("report_id", report.getReportNumber());
        payload.put("damage_item_no", request.damageItemNo());
        payload.putObject("sample").put("zone_no", request.zoneNo()).put("tree_no", request.treeNo());
        payload.put("facility_name", item == null ? report.getCropType() : item.facilityName());
        payload.put("growth_stage", request.growthStage());
        ArrayNode photos = payload.putArray("photos");
        photo(photos, request.frontEvidenceId(), "TREE", "FRONT");
        photo(photos, request.backEvidenceId(), "TREE", "BACK");
        photo(photos, request.groundEvidenceId(), "GROUND", null);
        return payload;
    }

    private void photo(ArrayNode photos, Long id, String target, String side) {
        photos.addObject().put("evidence_id", id.toString()).put("image_url", evidence.toDataUrl(evidence.get(id)))
                .put("target", target).put("side", side);
    }

    private static void validateResult(AiCallResult call, Collection<Long> evidenceIds) {
        JsonNode result = call.result();
        List<String> photoIds = result.path("photos").valueStream()
                .map(photo -> photo.path("evidence_id").asString("")).toList();
        JsonNode fallen = result.path("fallen_count");
        JsonNode attached = result.path("attached_count");
        boolean countsMatch = switch (call.nextAction() == null ? "" : call.nextAction()) {
            case "CONFIRM_MEASUREMENT" -> fallen.isInt() && fallen.asInt() >= 0 && attached.isInt() && attached.asInt() >= 0;
            // 다시 찍을 사진이 있으면 개수를 제안하지 않는다.
            case "RETAKE_PHOTOS" -> fallen.isNull() && attached.isNull();
            default -> false;
        };
        if (!countsMatch || !photoIds.equals(evidenceIds.stream().map(Object::toString).toList())
                || result.path("counter").path("engine").asString("").isBlank()) {
            throw new AiCallException("과실 카운트 응답 형식을 확인할 수 없습니다.");
        }
    }

    private Response response(FruitCount row) {
        Confirmed confirmed = row.confirmedAt == null ? null : new Confirmed(row.confirmedFallenCount,
                row.confirmedAttachedCount, row.confirmedFallenRate(), DemoClock.toKst(row.confirmedAt));
        return new Response(row.id, row.reportId, row.zoneNo, row.treeNo, row.damageItemNo, row.growthStage,
                row.frontEvidenceId, row.backEvidenceId, row.groundEvidenceId, row.status, row.nextAction,
                row.suggestion == null ? null : mapper.readTree(row.suggestion), row.source, row.errorMessage,
                confirmed, DemoClock.toKst(row.createdAt));
    }
}
