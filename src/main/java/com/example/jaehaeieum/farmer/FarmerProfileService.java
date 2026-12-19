package com.example.jaehaeieum.farmer;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.jaehaeieum.global.ApiException;

@Service
public class FarmerProfileService {

    private final FarmerProfileRepository profiles;
    private final FarmerFarmlandRepository farmlands;

    public FarmerProfileService(FarmerProfileRepository profiles, FarmerFarmlandRepository farmlands) {
        this.profiles = profiles;
        this.farmlands = farmlands;
    }

    @Transactional(readOnly = true)
    public Optional<ProfileResponse> find(String farmerId) {
        return profiles.findById(farmerId).map(profile -> toResponse(profile, farmlands.findByFarmerIdOrderBySortOrderAsc(farmerId)));
    }

    @Transactional
    public ProfileResponse save(String farmerId, ProfileRequest request) {
        OffsetDateTime now = OffsetDateTime.now();
        FarmerProfile profile = profiles.findById(farmerId).orElseGet(() -> {
            FarmerProfile created = new FarmerProfile();
            created.farmerId = farmerId;
            created.completedAt = now;
            return created;
        });
        profile.name = request.name().trim();
        profile.phone = request.phone().trim();
        profile.birthDate = request.birthDate() == null ? "" : request.birthDate().trim();
        profile.verified = request.verified();
        profile.bankName = request.bankName().trim();
        profile.accountNumber = request.accountNumber().trim();
        profile.agreedPrivacy = request.agreedPrivacy();
        profile.agreedRegistry = request.agreedRegistry();
        profile.agreedBank = request.agreedBank();
        profile.registryLinked = request.registryLinked();
        profile.updatedAt = now;
        profiles.save(profile);

        farmlands.deleteByFarmerId(farmerId);
        farmlands.flush();

        List<FarmerFarmland> savedParcels = new java.util.ArrayList<>();
        for (int i = 0; i < request.parcels().size(); i++) {
            ParcelDto dto = request.parcels().get(i);
            FarmerFarmland entity = new FarmerFarmland();
            entity.farmerId = farmerId;
            entity.parcelId = dto.id().trim();
            entity.name = dto.name().trim();
            entity.address = dto.address().trim();
            entity.region = dto.region() == null ? "" : dto.region().trim();
            entity.cropType = dto.cropType().trim();
            entity.cultivationAreaM2 = dto.cultivationAreaM2();
            entity.sortOrder = i;
            savedParcels.add(farmlands.save(entity));
        }

        return toResponse(profile, savedParcels);
    }

    @Transactional
    public ProfileResponse renameFarmland(String farmerId, String parcelId, String newName) {
        String trimmed = newName == null ? "" : newName.trim();
        if (trimmed.isEmpty() || trimmed.length() > 30) {
            throw ApiException.badRequest("INVALID_FARMLAND_NAME", "농지 이름은 1~30자로 입력해 주세요.");
        }
        FarmerProfile profile = profiles.findById(farmerId)
                .orElseThrow(() -> ApiException.notFound("신고자 프로필", farmerId));
        FarmerFarmland parcel = farmlands.findByFarmerIdAndParcelId(farmerId, parcelId)
                .orElseThrow(() -> ApiException.notFound("등록 농지", parcelId));
        parcel.name = trimmed;
        farmlands.save(parcel);
        profile.updatedAt = OffsetDateTime.now();
        profiles.save(profile);
        return toResponse(profile, farmlands.findByFarmerIdOrderBySortOrderAsc(farmerId));
    }

    @Transactional
    public void delete(String farmerId) {
        farmlands.deleteByFarmerId(farmerId);
        profiles.deleteById(farmerId);
    }

    private ProfileResponse toResponse(FarmerProfile profile, List<FarmerFarmland> parcels) {
        return new ProfileResponse(
                profile.name,
                profile.phone,
                profile.birthDate == null ? "" : profile.birthDate,
                profile.verified,
                profile.bankName,
                profile.accountNumber,
                profile.agreedPrivacy,
                profile.agreedRegistry,
                profile.agreedBank,
                profile.registryLinked,
                parcels.stream()
                        .map(p -> new ParcelDto(
                                p.parcelId,
                                p.name,
                                p.address,
                                p.region,
                                p.cropType,
                                p.cultivationAreaM2))
                        .toList(),
                profile.completedAt.toString());
    }

    public record ParcelDto(
            @NotBlank String id,
            @NotBlank String name,
            @NotBlank String address,
            String region,
            @NotBlank String cropType,
            Double cultivationAreaM2) {
    }

    public record ProfileRequest(
            @NotBlank String name,
            @NotBlank String phone,
            String birthDate,
            boolean verified,
            @NotBlank String bankName,
            @NotBlank String accountNumber,
            boolean agreedPrivacy,
            boolean agreedRegistry,
            boolean agreedBank,
            boolean registryLinked,
            @NotEmpty List<@Valid ParcelDto> parcels) {
    }

    public record ProfileResponse(
            String name,
            String phone,
            String birthDate,
            boolean verified,
            String bankName,
            String accountNumber,
            boolean agreedPrivacy,
            boolean agreedRegistry,
            boolean agreedBank,
            boolean registryLinked,
            List<ParcelDto> parcels,
            String completedAt) {
    }
}
