package com.example.jaehaeieum.allocation;

import java.util.List;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface TeamRepository extends JpaRepository<Team, Long> {

    List<Team> findAllByOrderById();

    List<Team> findByNameStartingWithAndAvailableMinutes(String prefix, int availableMinutes);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Team t order by t.id")
    List<Team> lockTeams();
}
