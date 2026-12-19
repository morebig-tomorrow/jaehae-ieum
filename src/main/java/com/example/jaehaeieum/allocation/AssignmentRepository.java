package com.example.jaehaeieum.allocation;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface AssignmentRepository extends JpaRepository<Assignment, Long> {

    List<Assignment> findByReportId(Long reportId);

    @Query("""
            select a from Assignment a
            where a.allocation.scheduledDate = :date and a.allocation.status = :status
            """)
    List<Assignment> findByDateAndStatus(LocalDate date, Allocation.Status status);
}
