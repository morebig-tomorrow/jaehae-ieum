package com.example.jaehaeieum.evidence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface EvidenceRepository extends JpaRepository<Evidence, Long> {

    List<Evidence> findByObservationIdAndReplacedAtIsNullOrderByIdAsc(Long observationId);

    List<Evidence> findByObservationIdInAndReplacedAtIsNullOrderByIdAsc(Collection<Long> observationIds);

    Optional<Evidence> findByIdempotencyKey(String idempotencyKey);
}
