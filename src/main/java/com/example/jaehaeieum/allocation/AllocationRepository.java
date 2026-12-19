package com.example.jaehaeieum.allocation;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

interface AllocationRepository extends JpaRepository<Allocation, Long> {

    Optional<Allocation> findByIdempotencyKey(String idempotencyKey);
}
