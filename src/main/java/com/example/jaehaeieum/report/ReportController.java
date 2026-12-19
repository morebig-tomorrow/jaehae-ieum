package com.example.jaehaeieum.report;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.jaehaeieum.report.dto.CreateReportRequest;
import com.example.jaehaeieum.report.dto.ReportDetailResponse;
import com.example.jaehaeieum.report.dto.ReviewResponse;
import com.example.jaehaeieum.report.dto.SubmitReportRequest;
import com.example.jaehaeieum.report.dto.UpdateReportRequest;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ReportDetailResponse> create(@Valid @RequestBody CreateReportRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        Report report = service.create(request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(service.detail(report.getId()));
    }

    @GetMapping("/{id}")
    public ReportDetailResponse get(@PathVariable Long id) {
        return service.detail(id);
    }

    @PatchMapping("/{id}")
    public ReportDetailResponse update(@PathVariable Long id, @Valid @RequestBody UpdateReportRequest request) {
        service.update(id, request);
        return service.detail(id);
    }

    @PostMapping("/{id}/review")
    public ReviewResponse review(@PathVariable Long id) {
        return service.review(id);
    }

    @PostMapping("/{id}/submit")
    public ReportDetailResponse submit(@PathVariable Long id,
            @Valid @RequestBody(required = false) SubmitReportRequest request) {
        service.submit(id, request);
        return service.detail(id);
    }
}
