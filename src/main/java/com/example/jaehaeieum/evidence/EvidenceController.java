package com.example.jaehaeieum.evidence;

import java.time.OffsetDateTime;

import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.jaehaeieum.analysis.AnalysisService;
import com.example.jaehaeieum.analysis.dto.PhotoCheckResponse;
import com.example.jaehaeieum.global.ApiException;

@RestController
@RequestMapping("/api/evidences")
public class EvidenceController {

    private final EvidenceService service;

    private final AnalysisService analysis;

    public EvidenceController(EvidenceService service, AnalysisService analysis) {
        this.service = service;
        this.analysis = analysis;
    }

    @PostMapping(value = "/check", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PhotoCheckResponse check(
            @RequestPart("file") MultipartFile file,
            @RequestParam Long disasterEventId,
            @RequestParam PhotoSubject subject) {
        return analysis.checkPhoto(disasterEventId, subject, file);
    }

    /** 사진 업로드. 받은 id를 신고 작성이나 추가 관찰 요청의 evidenceIds에 넣는다. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<EvidenceResponse> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime capturedAt,
            @RequestParam(required = false) EvidenceSource source,
            @RequestParam(required = false) PhotoSubject subject,
            @RequestParam(required = false) Integer damageItemNo,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        Evidence evidence = service.upload(file, capturedAt, source, subject, idempotencyKey, damageItemNo);
        return ResponseEntity.status(HttpStatus.CREATED).body(EvidenceResponse.from(evidence));
    }

    @GetMapping("/{id}")
    public EvidenceResponse get(@PathVariable Long id) {
        return EvidenceResponse.from(service.get(id));
    }

    @GetMapping("/{id}/content")
    public ResponseEntity<Resource> content(@PathVariable Long id) {
        Evidence evidence = service.get(id);
        Resource resource = service.loadContent(evidence);
        if (!resource.exists()) {
            throw ApiException.notFound("사진 파일", id);
        }
        MediaType type = evidence.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(evidence.getContentType());
        return ResponseEntity.ok().contentType(type).body(resource);
    }
}
