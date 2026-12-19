package com.example.jaehaeieum.disaster;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DisasterEventRepository extends JpaRepository<DisasterEvent, Long> {
}
