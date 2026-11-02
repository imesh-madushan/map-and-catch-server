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
import java.util.List;

/**
 * Demo data for development only. It is never created in production: the bean does not exist unless
 * ENVIRONMENT=local, and it can be switched off with LOCAL_SEED=false. Data every environment needs, such as
 * the level settings, belongs in the Flyway migrations instead.
 *
 * <p>The player "demo" (password "demo1234") has levels 1 and 2 finished, so a fresh local database lands
 * on level 3. Eight more players have finished between 1 and 5 levels, each with their own pace and mistakes, so
 * the leaderboard looks like a real one. They are created once, so restarts keep any progress made afterwards,
 * and LOCAL_RESET=true brings them back.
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

    /** A player who has already been through some levels. Every one answers at their own pace, so no two scores match. */
    private record Rival(String username, String name, int finishedLevels, int pointsPerAnswer, int secondsPerAnswer, int mistakesPerLevel) {}

    private static final List<Rival> RIVALS = List.of(
            new Rival("amara_silva", "Amara Silva", 5, 104, 9, 0),
            new Rival("liam_chen", "Liam Chen", 4, 99, 11, 1),
            new Rival("sofia_rossi", "Sofia Rossi", 4, 93, 13, 0),
            new Rival("noah_kim", "Noah Kim", 3, 101, 10, 2),
            new Rival("priya_nair", "Priya Nair", 3, 86, 15, 1),
            new Rival("mateo_garcia", "Mateo Garcia", 2, 96, 12, 0),
            new Rival("hana_sato", "Hana Sato", 2, 81, 17, 1),
            new Rival("omar_haddad", "Omar Haddad", 1, 88, 14, 0));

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

        finishLevels(player, FINISHED_LEVELS, POINTS_PER_ANSWER, SECONDS_PER_ANSWER, 0);
        log.info("Local seed: created player '{}' with levels 1 to {} finished", USERNAME, FINISHED_LEVELS);

        for (Rival rival : RIVALS) {
            if (players.findByUsernameIgnoreCase(rival.username()).isPresent()) {
                continue;
            }

            ApiDtos.Token rivalToken = auth.register(new ApiDtos.Register(rival.username(), rival.name(), PASSWORD));
            finishLevels(auth.player(rivalToken.playerId()), rival.finishedLevels(), rival.pointsPerAnswer(), rival.secondsPerAnswer(), rival.mistakesPerLevel());
        }

        log.info("Local seed: created {} players so the leaderboard has company", RIVALS.size());
    }

    private void finishLevels(Player player, int count, int pointsPerAnswer, int secondsPerAnswer, int mistakesPerLevel) {
        for (int levelNo = 1; levelNo <= count; levelNo++) {
            PlayerLevel attempt = new PlayerLevel(player, levels.settings(levelNo), levelNo);
            int required = attempt.getLevel().getRequiredCorrect();

            for (int mistake = 0; mistake < mistakesPerLevel; mistake++) {
                attempt.loseHearts(PlayerLevel.WORLD_HEARTS_LOST, Instant.now());
            }

            for (int answer = 0; answer < required; answer++) {
                attempt.recordCorrectAnswer(pointsPerAnswer, Instant.now());
            }

            attempt.finishBonus();
            attempt.addPlayTime((long) required * secondsPerAnswer);
            attempts.save(attempt);
        }
    }
}
