package com.example.jaehaeieum.inspection;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;

import com.example.jaehaeieum.evidence.EvidenceService;
import com.example.jaehaeieum.evidence.EvidenceSource;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.observation.TimelineService;
import com.example.jaehaeieum.report.DamageItem;
import com.example.jaehaeieum.report.DamageQuantity;
import com.example.jaehaeieum.report.ReportService;
import com.example.jaehaeieum.report.ReportStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class InspectionService {
    public enum Value {
        MATCH, MISMATCH, CONFIRMED, NOT_CONFIRMED, NOT_APPLICABLE, UNABLE_TO_CONFIRM
    }

    public record ChecklistResult(@NotBlank String itemId, @NotBlank String label, Value value,
            @PositiveOrZero BigDecimal measuredValue, String memo, List<@NotNull Long> evidenceIds,
            @Size(max = 30) String measuredUnit, @Min(1) @Max(10) Integer damageItemNo) {
    }

    public record ItemResult(@Min(1) @Max(10) int damageItemNo, @Valid DamageQuantity inspectedQuantity,
            List<@NotNull Long> evidenceIds) {
        public ItemResult {
            evidenceIds = evidenceIds == null ? List.of() : evidenceIds;
        }
    }

    public record Request(@NotBlank @Size(max = 255) String inspectorName, OffsetDateTime inspectedAt,
            @NotNull List<@Valid @NotNull ChecklistResult> checklistResults, BigDecimal inspectedDamageAreaM2,
            @NotNull List<@NotNull Long> evidenceIds, String notes, String damageScopeNote, String relevanceNote,
            @Size(max = 10) List<@Valid @NotNull ItemResult> itemResults) {
        public Request {
            itemResults = itemResults == null ? List.of() : itemResults;
        }
    }

    public record Response(Long id, Long reportId, String inspectorName, OffsetDateTime inspectedAt,
            List<ChecklistResult> checklistResults, BigDecimal inspectedDamageAreaM2, List<Long> evidenceIds,
            String notes, String damageScopeNote, String relevanceNote, List<ItemResult> itemResults) {
    }

    private final InspectionRepository inspections;
    private final FruitCountRepository fruitCounts;
    private final ReportService reports;
    private final EvidenceService evidence;
    private final DemoClock clock;
    private final ObjectMapper mapper;
    private final TimelineService timelines;
    private final TransactionTemplate writes;

    public InspectionService(InspectionRepository inspections, FruitCountRepository fruitCounts,
            ReportService reports, EvidenceService evidence, DemoClock clock, ObjectMapper mapper,
            TimelineService timelines, PlatformTransactionManager transactions) {
        this.inspections = inspections;
        this.fruitCounts = fruitCounts;
        this.reports = reports;
        this.evidence = evidence;
        this.clock = clock;
        this.mapper = mapper;
        this.timelines = timelines;
        this.writes = new TransactionTemplate(transactions);
    }

    @Transactional
    public void start(Long reportId) {
        if (reports.get(reportId).getStatus() != ReportStatus.IN_PROGRESS) {
            reports.changeStatus(reportId, ReportStatus.IN_PROGRESS);
        }
    }

    public Response record(Long reportId, Request request, String key) {
        if (key != null && (key.isBlank() || key.length() > 255)) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY", "요청 식별자는 1~255자여야 합니다.");
        }
        try {
            return writes.execute(status -> save(reportId, request, key));
        } catch (DataIntegrityViolationException | OptimisticLockingFailureException concurrentWrite) {
            var previous = inspections.findByReportId(reportId);
            if (previous.isPresent() && key != null && key.equals(previous.get().idempotencyKey)) {
                return get(reportId);
            }
            throw ApiException.conflict("INSPECTION_CONFLICT", "조사 결과 또는 현장 사진이 동시에 등록되었습니다.");
        }
    }

    private Response save(Long reportId, Request request, String key) {
        var existing = inspections.findByReportId(reportId);
        if (existing.isPresent()) {
            Inspection previous = existing.get();
            if (key != null && key.equals(previous.idempotencyKey)) {
                return response(previous);
            }
            throw ApiException.conflict("INSPECTION_ALREADY_RECORDED", "이미 등록된 조사 결과가 있습니다.");
        }
        var report = reports.get(reportId);
        validateArea(request.inspectedDamageAreaM2(), report.getCultivationAreaM2());
        Set<Long> evidenceIds = new HashSet<>(request.evidenceIds());
        if (evidenceIds.size() != request.evidenceIds().size()) {
            throw ApiException.badRequest("DUPLICATE_EVIDENCE", "현장 사진이 중복되었습니다.");
        }
        for (Long evidenceId : evidenceIds) {
            var photo = evidence.get(evidenceId);
            if (photo.getSource() != EvidenceSource.INSPECTOR || photo.getObservationId() != null
                    || inspections.existsByEvidenceIdsContaining(evidenceId)) {
                throw ApiException.badRequest("INVALID_INSPECTION_EVIDENCE", "이 조사에 연결할 수 없는 현장 사진입니다.");
            }
        }
        if (!evidenceIds.isEmpty() && fruitCounts.usedByOtherReport(evidenceIds, reportId)) {
            throw ApiException.badRequest("INVALID_INSPECTION_EVIDENCE", "이 조사에 연결할 수 없는 현장 사진입니다.");
        }
        Map<Integer, DamageItem> damageItems = report.getDamageItems().stream()
                .collect(Collectors.toMap(DamageItem::itemNo, Function.identity()));
        Set<String> itemIds = new HashSet<>();
        for (var item : request.checklistResults()) {
            if (!itemIds.add(item.itemId())) {
                throw ApiException.badRequest("DUPLICATE_CHECKLIST_ITEM", "체크리스트 항목이 중복되었습니다.");
            }
            DamageItem damageItem = item.damageItemNo() == null ? null : requireDamageItem(damageItems, item.damageItemNo());
            String unit = item.measuredUnit();
            if (item.measuredValue() != null && item.damageItemNo() != null && (unit == null || unit.isBlank())) {
                throw ApiException.badRequest("MEASUREMENT_UNIT_REQUIRED", "항목별 측정값의 단위를 입력해 주세요.");
            }
            if (unit == null || "㎡".equals(unit)) {
                validateArea(item.measuredValue(), damageItem == null
                        ? report.getCultivationAreaM2() : damageItem.totalAreaM2());
            }
            if (item.evidenceIds() != null && !evidenceIds.containsAll(item.evidenceIds())) {
                throw ApiException.badRequest("INVALID_INSPECTION_EVIDENCE", "체크리스트 사진을 현장조사 사진에 포함해 주세요.");
            }
        }
        Set<Integer> measuredItems = new HashSet<>();
        for (var result : request.itemResults()) {
            DamageItem damageItem = requireDamageItem(damageItems, result.damageItemNo());
            if (!measuredItems.add(result.damageItemNo())) {
                throw ApiException.badRequest("DUPLICATE_DAMAGE_ITEM", "같은 피해 항목의 실측 결과가 중복되었습니다.");
            }
            if (result.inspectedQuantity() != null) {
                validateArea(result.inspectedQuantity().squareMetres(), damageItem.totalAreaM2());
            }
            if (!evidenceIds.containsAll(result.evidenceIds())) {
                throw ApiException.badRequest("INVALID_INSPECTION_EVIDENCE", "항목별 사진을 현장조사 사진에 포함해 주세요.");
            }
        }
        reports.changeStatus(reportId, ReportStatus.INSPECTED);
        Inspection inspection = new Inspection();
        inspection.reportId = reportId;
        inspection.inspectorName = request.inspectorName();
        inspection.inspectedAt = request.inspectedAt() == null ? clock.now() : request.inspectedAt();
        inspection.checklistResults = mapper.writeValueAsString(request.checklistResults());
        inspection.itemResults = mapper.writeValueAsString(request.itemResults());
        inspection.inspectedDamageAreaM2 = request.inspectedDamageAreaM2();
        inspection.evidenceIds.addAll(request.evidenceIds());
        inspection.notes = request.notes();
        inspection.damageScopeNote = request.damageScopeNote();
        inspection.relevanceNote = request.relevanceNote();
        inspection.idempotencyKey = key;
        inspection.throughObservationId = timelines.timeline(reportId).entries().stream()
                .mapToLong(entry -> entry.observation().id()).max().orElse(0);
        return response(inspections.save(inspection));
    }

    @Transactional(readOnly = true)
    public OptionalLong throughObservationId(Long reportId) {
        return inspections.findByReportId(reportId)
                .map(row -> OptionalLong.of(row.throughObservationId)).orElseGet(OptionalLong::empty);
    }

    @Transactional(readOnly = true)
    public Response get(Long reportId) {
        return response(inspections.findByReportId(reportId)
                .orElseThrow(() -> ApiException.notFound("현장조사", reportId)));
    }

    @Transactional
    public Response lockForDocumentUpdate(Long reportId) {
        return response(inspections.findLockedByReportId(reportId)
                .orElseThrow(() -> ApiException.notFound("현장조사", reportId)));
    }

    private Response response(Inspection row) {
        List<ChecklistResult> checklist = mapper.readValue(row.checklistResults, new TypeReference<>() {});
        return new Response(row.id, row.reportId, row.inspectorName, DemoClock.toKst(row.inspectedAt),
                checklist, row.inspectedDamageAreaM2, List.copyOf(row.evidenceIds),
                row.notes, row.damageScopeNote, row.relevanceNote,
                row.itemResults == null ? List.of() : mapper.readValue(row.itemResults, new TypeReference<>() {}));
    }

    private DamageItem requireDamageItem(Map<Integer, DamageItem> items, int number) {
        DamageItem item = items.get(number);
        if (item == null) {
            throw ApiException.badRequest("INVALID_DAMAGE_ITEM", "신고서에 없는 피해 항목입니다.");
        }
        return item;
    }

    private void validateArea(BigDecimal area, BigDecimal cultivationArea) {
        if (area != null && (area.signum() < 0 || cultivationArea != null && area.compareTo(cultivationArea) > 0)) {
            throw ApiException.badRequest("INVALID_AREA", "현장 측정 면적은 0 이상이고 경작 면적 이하여야 합니다.");
        }
    }
}
