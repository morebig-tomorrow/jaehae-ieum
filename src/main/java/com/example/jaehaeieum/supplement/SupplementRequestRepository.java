package com.example.jaehaeieum.supplement;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface SupplementRequestRepository extends JpaRepository<SupplementRequest, Long> {

    boolean existsByAnalysisId(Long analysisId);

    List<SupplementRequest> findByReportIdOrderByIdDesc(Long reportId);

    @Modifying
    @Query(value = """
            INSERT INTO supplement_requests
                (report_id, observation_id, analysis_id, document, review_status, created_at, version)
            VALUES (:reportId, :observationId, :analysisId, :document, 'PENDING', :createdAt, 0)
            ON CONFLICT (analysis_id) DO NOTHING
            """, nativeQuery = true)
    void insertPending(Long reportId, Long observationId, Long analysisId, String document, OffsetDateTime createdAt);
}
