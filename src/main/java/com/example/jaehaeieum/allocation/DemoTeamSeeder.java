package com.example.jaehaeieum.allocation;

import java.util.List;
import java.util.Set;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "jaehae.demo.seed-data", havingValue = "true")
class DemoTeamSeeder implements ApplicationRunner {

    private final TeamRepository repository;

    DemoTeamSeeder(TeamRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (repository.count() == 0) {
            repository.saveAll(List.of(
                    new Team("가상 조사팀 1", 360, Set.of("남원읍")),
                    new Team("가상 조사팀 2", 360, Set.of("남원읍", "표선면")),
                    new Team("가상 조사팀 3", 360, Set.of("표선면")),
                    new Team("가상 조사팀 4", 360, Set.of("표선면", "성산읍")),
                    new Team("가상 조사팀 5", 360, Set.of("성산읍")),
                    new Team("가상 조사팀 6", 360, Set.of("성산읍", "남원읍"))));
        }
    }
}
