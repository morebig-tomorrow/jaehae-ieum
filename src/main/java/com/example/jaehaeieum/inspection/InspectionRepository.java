package com.example.jaehaeieum.inspection;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface InspectionRepository extends JpaRepository<Inspection, Long> {
    Optional<Inspection> findByReportId(Long reportId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Inspection> findLockedByReportId(Long reportId);

    boolean existsByEvidenceIdsContaining(Long evidenceId);
}
