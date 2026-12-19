package com.example.jaehaeieum.report;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import jakarta.persistence.LockModeType;

public interface ReportRepository extends JpaRepository<Report, Long> {

    /** 초안 수정과 확정이 겹치지 않게 신고 행을 잠근다. 확정 뒤에 사진이 바뀌는 일을 막는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Report> findLockedById(Long id);

    Optional<Report> findByIdempotencyKey(String idempotencyKey);

    long countByReportNumberStartingWith(String prefix);

    boolean existsByReportNumber(String reportNumber);

    List<Report> findAllByOrderByIdDesc();

    List<Report> findByStatusOrderByIdDesc(ReportStatus status);

    List<Report> findByFarmerIdOrderByIdDesc(String farmerId);
}
