package com.example.jaehaeieum.observation;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MonitoringCheckpointRepository extends JpaRepository<MonitoringCheckpoint, Long> {

    List<MonitoringCheckpoint> findByReportIdOrderByDayNumberAsc(Long reportId);
}
