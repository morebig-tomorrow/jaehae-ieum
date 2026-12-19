package com.example.jaehaeieum.observation.dto;

import java.time.LocalDate;

import com.example.jaehaeieum.observation.MonitoringCheckpoint;
import com.example.jaehaeieum.observation.MonitoringCheckpoint.CheckpointState;

public record CheckpointResponse(int dayNumber, LocalDate dueDate, String tasks, CheckpointState state,
        Long observationId) {

    public static CheckpointResponse from(MonitoringCheckpoint c, LocalDate today) {
        return new CheckpointResponse(c.getDayNumber(), c.getDueDate(), c.getTasks(), c.stateOn(today),
                c.getObservationId());
    }
}
