package com.example.jaehaeieum.supplement;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

interface SupplementRequestRepository extends JpaRepository<SupplementRequest, Long> {

    List<SupplementRequest> findByReportIdOrderByIdDesc(Long reportId);
}
