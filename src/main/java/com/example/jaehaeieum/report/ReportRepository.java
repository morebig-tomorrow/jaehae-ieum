package com.example.jaehaeieum.report;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportRepository extends JpaRepository<Report, Long> {

    Optional<Report> findByIdempotencyKey(String idempotencyKey);

    long countByReportNumberStartingWith(String prefix);

    boolean existsByReportNumber(String reportNumber);

    List<Report> findAllByOrderByIdDesc();

    List<Report> findByStatusOrderByIdDesc(ReportStatus status);

    List<Report> findByFarmerIdOrderByIdDesc(String farmerId);
}
