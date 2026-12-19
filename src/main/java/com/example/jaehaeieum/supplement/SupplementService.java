package com.example.jaehaeieum.supplement;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.example.jaehaeieum.analysis.SupplementRecommendedEvent;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.report.ReportService;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Service
class SupplementService {

    private final SupplementRequestRepository repository;
    private final ReportService reports;
    private final ObjectMapper mapper;
    private final DemoClock clock;

    SupplementService(SupplementRequestRepository repository, ReportService reports, ObjectMapper mapper,
            DemoClock clock) {
        this.repository = repository;
        this.reports = reports;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public boolean exists(Long analysisId) {
        return repository.existsByAnalysisId(analysisId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveDraft(SupplementRecommendedEvent event, ObjectNode document) {
        repository.insertPending(event.reportId(), event.observationId(), event.analysisId(),
                mapper.writeValueAsString(document), clock.now());
    }

    @Transactional(readOnly = true)
    public List<SupplementResponse> findByReport(Long reportId) {
        reports.get(reportId);
        return repository.findByReportIdOrderByIdDesc(reportId).stream()
                .map(request -> request.toResponse(mapper))
                .toList();
    }

    @Transactional
    public SupplementResponse review(Long id, SupplementReviewStatus status) {
        if (status == SupplementReviewStatus.PENDING) {
            throw ApiException.badRequest("INVALID_REVIEW_STATUS", "승인, 보류 또는 추가 확인을 선택하세요.");
        }
        SupplementRequest request = repository.findById(id)
                .orElseThrow(() -> ApiException.notFound("보완 요청", id));
        request.review(status, clock.now());
        return request.toResponse(mapper);
    }
}
