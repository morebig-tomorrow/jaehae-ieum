package com.example.jaehaeieum.supplement;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.jaehaeieum.report.ReportService;
import com.example.jaehaeieum.report.ReportStatus;
import com.example.jaehaeieum.report.dto.ReportResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@RestController
@RequestMapping("/api")
class SupplementController {

    private final SupplementService supplements;
    private final ReportService reports;

    SupplementController(SupplementService supplements, ReportService reports) {
        this.supplements = supplements;
        this.reports = reports;
    }

    @GetMapping("/reports")
    public List<ReportResponse> reports(@RequestParam(required = false) ReportStatus status) {
        List<ReportResponse> results = reports.findSummaries(status);
        return status == null ? results.stream().filter(report -> report.status() != ReportStatus.DRAFT).toList()
                : results;
    }

    @GetMapping("/reports/{reportId}/supplements")
    public List<SupplementResponse> supplements(@PathVariable Long reportId) {
        return supplements.findByReport(reportId);
    }

    @PatchMapping("/supplements/{id}")
    public SupplementResponse review(@PathVariable Long id, @Valid @RequestBody ReviewRequest request) {
        return supplements.review(id, request.reviewStatus());
    }

    record ReviewRequest(@NotNull SupplementReviewStatus reviewStatus) {
    }
}
