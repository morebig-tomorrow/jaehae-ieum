package com.example.jaehaeieum.observation;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ObservationRepository extends JpaRepository<Observation, Long> {

    List<Observation> findByReportIdOrderByObservedAtAscIdAsc(Long reportId);

    Optional<Observation> findFirstByReportIdAndObservationType(Long reportId, ObservationType type);

    Optional<Observation> findByIdempotencyKey(String idempotencyKey);
}
