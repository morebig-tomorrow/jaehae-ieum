package com.example.jaehaeieum.farmer;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

interface FarmerFarmlandRepository extends JpaRepository<FarmerFarmland, Long> {
    List<FarmerFarmland> findByFarmerIdOrderBySortOrderAsc(String farmerId);

    Optional<FarmerFarmland> findByFarmerIdAndParcelId(String farmerId, String parcelId);

    void deleteByFarmerId(String farmerId);
}
