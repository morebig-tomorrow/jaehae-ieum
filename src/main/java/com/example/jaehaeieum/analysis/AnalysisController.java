package com.example.jaehaeieum.analysis;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.jaehaeieum.analysis.dto.AnalysisResponse;

@RestController
@RequestMapping("/api/observations")
public class AnalysisController {

    private final AnalysisService service;

    public AnalysisController(AnalysisService service) {
        this.service = service;
    }

    /**
     * 추가 관찰을 이전 관찰과 비교한다. 같은 입력으로 다시 부르면 저장된 결과를 돌려주고,
     * 이전 시도가 FAILED였으면 다시 실행한다.
     */
    @PostMapping("/{id}/analyze")
    public AnalysisResponse analyze(@PathVariable Long id) {
        return service.toResponse(service.analyzeObservation(id));
    }
}
