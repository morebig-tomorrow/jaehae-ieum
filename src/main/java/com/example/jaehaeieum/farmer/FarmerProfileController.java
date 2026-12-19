package com.example.jaehaeieum.farmer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 신고자 프로필 및 등록 농지(밭 이름 포함) 조회·저장·수정·초기화 API.
 * 로그인이 없는 MVP라 farmerId는 시연용 식별자(예: demo-farmer)를 사용한다.
 */
@RestController
@RequestMapping("/api/farmers/{farmerId}/profile")
public class FarmerProfileController {

    private final FarmerProfileService service;

    public FarmerProfileController(FarmerProfileService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<FarmerProfileService.ProfileResponse> get(@PathVariable String farmerId) {
        return service.find(farmerId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping
    public FarmerProfileService.ProfileResponse save(
            @PathVariable String farmerId,
            @Valid @RequestBody FarmerProfileService.ProfileRequest request) {
        return service.save(farmerId, request);
    }

    @PatchMapping("/farmlands/{parcelId}")
    public FarmerProfileService.ProfileResponse renameFarmland(
            @PathVariable String farmerId,
            @PathVariable String parcelId,
            @Valid @RequestBody RenameFarmlandRequest request) {
        return service.renameFarmland(farmerId, parcelId, request.name());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String farmerId) {
        service.delete(farmerId);
    }

    public record RenameFarmlandRequest(@NotBlank String name) {
    }
}
