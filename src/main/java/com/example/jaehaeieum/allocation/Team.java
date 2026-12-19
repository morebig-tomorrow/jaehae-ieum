package com.example.jaehaeieum.allocation;

import java.util.List;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "inspection_teams")
class Team {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private int availableMinutes;

    @ElementCollection
    private Set<String> permittedRegions;

    protected Team() {
    }

    Team(String name, int availableMinutes, Set<String> permittedRegions) {
        this.name = name;
        this.availableMinutes = availableMinutes;
        this.permittedRegions = Set.copyOf(permittedRegions);
    }

    void changeAvailableMinutes(int minutes) {
        availableMinutes = minutes;
    }

    Summary summary() {
        return new Summary(id, name, availableMinutes, permittedRegions.stream().sorted().toList());
    }

    record Summary(Long id, String name, int availableMinutes, List<String> permittedRegions) {
    }
}
