package com.example.jaehaeieum.evidence;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    /** AI가 그대로 읽을 수 있는 형식만 받는다. HEIC 같은 형식은 화면에서 JPEG로 바꿔 올린다. */
    static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png");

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
    public Evidence upload(MultipartFile file, OffsetDateTime capturedAt, EvidenceSource source, PhotoSubject subject,
            String idempotencyKey, Integer damageItemNo) {
        if (idempotencyKey != null) {
            var existing = repository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }
        if (damageItemNo != null && (damageItemNo < 1 || damageItemNo > 10)) {
            throw ApiException.badRequest("INVALID_DAMAGE_ITEM", "사진의 피해 항목 번호는 1부터 10까지입니다.");
        }
        String contentType = validatePhoto(file);
        String key;
        try (var in = file.getInputStream()) {
            key = storage.store(in, file.getOriginalFilename());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Evidence evidence = new Evidence(key, file.getOriginalFilename(), contentType, file.getSize(), capturedAt,
                clock.now(), source == null ? EvidenceSource.FARMER : source, subject, idempotencyKey);
        evidence.setDamageItemNo(damageItemNo);
        return repository.save(evidence);
    }

    public void validateDamageItems(Long observationId, Collection<Integer> itemNos) {
        for (Evidence evidence : findByObservation(observationId)) {
            if (evidence.getDamageItemNo() != null && !itemNos.contains(evidence.getDamageItemNo())) {
                throw ApiException.badRequest("INVALID_DAMAGE_ITEM", "사진이 연결된 피해 항목을 확인해 주세요.");
            }
        }
    }

    private static String validatePhoto(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("EMPTY_FILE", "사진 파일이 비어 있습니다.");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_TYPES.contains(contentType.toLowerCase(java.util.Locale.ROOT))) {
            throw ApiException.badRequest("UNSUPPORTED_IMAGE_TYPE", "JPEG 또는 PNG 사진만 올릴 수 있습니다.");
        }
        return contentType;
    }

    /** 신고 전 확인용 사진. 시도한 파일은 저장소에 남기지 않는다. */
    public String toDataUrl(MultipartFile photo) {
        String type = validatePhoto(photo);
        try {
            return "data:" + type + ";base64," + Base64.getEncoder().encodeToString(photo.getBytes());
        } catch (IOException e) {
            throw ApiException.badRequest("UNREADABLE_PHOTO", "사진을 읽지 못했습니다. 다시 골라 주세요.");
        }
    }

    public Evidence get(Long id) {
        return repository.findById(id).orElseThrow(() -> ApiException.notFound("사진", id));
    }

    public Resource loadContent(Evidence evidence) {
        return storage.load(evidence.getStorageKey());
    }

    /** AI Service에 보낼 data URL(base64). 사진 전달 방식은 AI 계약 v0.2 합의에 따라 data URL을 쓴다. */
    public String toDataUrl(Evidence evidence) {
        try (InputStream in = loadContent(evidence).getInputStream()) {
            String type = evidence.getContentType() == null ? "image/jpeg" : evidence.getContentType();
            return "data:" + type + ";base64," + Base64.getEncoder().encodeToString(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("사진을 읽지 못했습니다: " + evidence.getId(), e);
        }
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
