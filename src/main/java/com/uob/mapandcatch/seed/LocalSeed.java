package com.uob.mapandcatch.seed;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.entity.PlayerLevel;
import com.uob.mapandcatch.repository.PlayerLevelRepository;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.service.AuthService;
import com.uob.mapandcatch.service.LevelService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Demo data for development only. It is never created in production: the bean does not exist unless
 * ENVIRONMENT=local, and it can be switched off with LOCAL_SEED=false. Data every environment needs, such as
 * the level settings, belongs in the Flyway migrations instead.
 *
 * <p>The player "demo" (password "demo1234") has levels 1 and 2 finished, so a fresh local database lands
 * on level 3. It is created once, so restarts keep any progress made afterwards, and LOCAL_RESET=true
 * brings it back.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnExpression("'${mapandcatch.environment}' == 'local' and ${mapandcatch.local.seed}")
public class LocalSeed implements ApplicationRunner {
    static final String USERNAME = "demo";
    static final String PASSWORD = "demo1234";
    private static final int FINISHED_LEVELS = 2;
    private static final int POINTS_PER_ANSWER = 90;
    private static final int SECONDS_PER_ANSWER = 12;

    private final AuthService auth;
    private final PlayerRepository players;
    private final PlayerLevelRepository attempts;
    private final LevelService levels;

    @Override
    public void run(ApplicationArguments args) {
        if (players.findByUsernameIgnoreCase(USERNAME).isPresent()) {
            log.info("Local seed: player '{}' already exists", USERNAME);
            return;
        }

        ApiDtos.Token token = auth.register(new ApiDtos.Register(USERNAME, "Demo", PASSWORD));
        Player player = auth.player(token.playerId());

        for (int levelNo = 1; levelNo <= FINISHED_LEVELS; levelNo++) {
            PlayerLevel attempt = new PlayerLevel(player, levels.settings(levelNo), levelNo, true);
            int required = attempt.getLevel().getRequiredCorrect();

            for (int answer = 0; answer < required; answer++) {
                attempt.recordCorrectAnswer(POINTS_PER_ANSWER, Instant.now());
            }

            attempt.finishBonus();
            attempt.addPlayTime((long) required * SECONDS_PER_ANSWER);
            attempts.save(attempt);
        }

        log.info("Local seed: created player '{}' with levels 1 to {} finished", USERNAME, FINISHED_LEVELS);
    }
}
