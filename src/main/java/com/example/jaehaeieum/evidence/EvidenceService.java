package com.example.jaehaeieum.evidence;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;

@Service
@Transactional(readOnly = true)
public class EvidenceService {

    private final EvidenceRepository repository;
    private final EvidenceStorage storage;
    private final DemoClock clock;

    public EvidenceService(EvidenceRepository repository, EvidenceStorage storage, DemoClock clock) {
        this.repository = repository;
        this.storage = storage;
        this.clock = clock;
    }

    /** 같은 Idempotency-Key로 다시 올리면 새로 저장하지 않고 처음 결과를 돌려준다. */
    @Transactional
    public Evidence upload(MultipartFile file, OffsetDateTime capturedAt, EvidenceSource source, String idempotencyKey) {
        if (idempotencyKey != null) {
            var existing = repository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("EMPTY_FILE", "사진 파일이 비어 있습니다.");
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw ApiException.badRequest("NOT_AN_IMAGE", "이미지 파일만 올릴 수 있습니다.");
        }
        String key;
        try (var in = file.getInputStream()) {
            key = storage.store(in, file.getOriginalFilename());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return repository.save(new Evidence(key, file.getOriginalFilename(), contentType, file.getSize(), capturedAt,
                clock.now(), source == null ? EvidenceSource.FARMER : source, idempotencyKey));
    }

    public Evidence get(Long id) {
        return repository.findById(id).orElseThrow(() -> ApiException.notFound("사진", id));
    }

    public Resource loadContent(Evidence evidence) {
        return storage.load(evidence.getStorageKey());
    }

    /** 업로드한 사진을 관찰에 연결한다. 호출한 쪽의 트랜잭션 안에서 실행된다. */
    @Transactional
    public List<Evidence> attach(Collection<Long> evidenceIds, Long observationId) {
        if (evidenceIds == null || evidenceIds.isEmpty()) return List.of();
        var ids = new LinkedHashSet<>(evidenceIds);
        Map<Long, Evidence> found = repository.findAllById(ids).stream()
                .collect(Collectors.toMap(Evidence::getId, Function.identity()));
        for (Long id : ids) {
            Evidence evidence = found.get(id);
            if (evidence == null) throw ApiException.notFound("사진", id);
            evidence.attachTo(observationId);
        }
        return ids.stream().map(found::get).toList();
    }

    public List<Evidence> findByObservation(Long observationId) {
        return repository.findByObservationIdOrderByIdAsc(observationId);
    }

    public Map<Long, List<Evidence>> findByObservations(Collection<Long> observationIds) {
        if (observationIds.isEmpty()) return Map.of();
        return repository.findByObservationIdInOrderByIdAsc(observationIds).stream()
                .collect(Collectors.groupingBy(Evidence::getObservationId));
    }
}
