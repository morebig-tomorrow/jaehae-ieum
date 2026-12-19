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

    /** 조사와 이동을 합친 하루 8시간. 시연용 가정값이다. */
    private static final int DAY_MINUTES = 480;
    /** 이동 시간을 계산하지 않던 때의 가상 팀 가용 시간 */
    private static final int OLD_DAY_MINUTES = 360;

    private final TeamRepository repository;

    DemoTeamSeeder(TeamRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        repository.findByNameStartingWithAndAvailableMinutes("가상 조사팀", OLD_DAY_MINUTES)
                .forEach(team -> team.changeAvailableMinutes(DAY_MINUTES));
        if (repository.count() == 0) {
            repository.saveAll(List.of(
                    new Team("가상 조사팀 1", DAY_MINUTES, Set.of("남원읍")),
                    new Team("가상 조사팀 2", DAY_MINUTES, Set.of("남원읍", "표선면")),
                    new Team("가상 조사팀 3", DAY_MINUTES, Set.of("표선면")),
                    new Team("가상 조사팀 4", DAY_MINUTES, Set.of("표선면", "성산읍")),
                    new Team("가상 조사팀 5", DAY_MINUTES, Set.of("성산읍")),
                    new Team("가상 조사팀 6", DAY_MINUTES, Set.of("성산읍", "남원읍"))));
        }
    }
}
