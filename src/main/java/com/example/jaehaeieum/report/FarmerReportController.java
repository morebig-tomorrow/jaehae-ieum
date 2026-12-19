package com.example.jaehaeieum.report;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.example.jaehaeieum.report.dto.ReportResponse;

/**
 * 농민 화면용 조회. 관리자 신고 목록(GET /api/reports)은 Backend B가 만든다.
 * 로그인이 없는 MVP라 farmerId는 화면이 정한 시연용 값이다.
 */
@RestController
public class FarmerReportController {

    private final ReportService service;

    public FarmerReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping("/api/farmers/{farmerId}/reports")
    public List<ReportResponse> list(@PathVariable String farmerId) {
        return service.findByFarmer(farmerId);
    }
}
