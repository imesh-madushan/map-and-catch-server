package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.entity.PlayerLevel;
import com.uob.mapandcatch.enums.AttemptStatus;
import com.uob.mapandcatch.repository.PlayerLevelRepository;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.seed.LocalSeed;
import com.uob.mapandcatch.service.AuthService;
import com.uob.mapandcatch.service.LevelService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@IntegrationTest
@Transactional
@TestPropertySource(properties = {"mapandcatch.environment=local", "mapandcatch.local.seed=true"})
class LocalSeedTests {
    @Autowired LocalSeed seed;
    @Autowired PlayerRepository players;
    @Autowired PlayerLevelRepository attempts;
    @Autowired AuthService auth;
    @Autowired LevelService levels;
    @Autowired JdbcTemplate jdbc;

    @Test
    void createsTheDemoPlayerOnceWithTwoFinishedLevels() {
        players.findByUsernameIgnoreCase("demo").ifPresent(existing -> {
            jdbc.update("DELETE FROM player_session WHERE player_id = ?", existing.getId());
            attempts.deleteAll(attempts.findByPlayer_IdOrderByLevelNoAsc(existing.getId()));
            players.delete(existing);
            players.flush();
        });

        seed.run(null);
        seed.run(null);

        Player demo = players.findByUsernameIgnoreCase("demo").orElseThrow();
        assertEquals(demo.getId(), auth.login(new ApiDtos.Login("demo", "demo1234")).playerId());

        List<PlayerLevel> finished = attempts.findByPlayer_IdOrderByLevelNoAsc(demo.getId());
        assertEquals(2, finished.size());
        assertTrue(finished.stream().allMatch(attempt -> attempt.getStatus() == AttemptStatus.COMPLETED));

        List<ApiDtos.LevelView> list = levels.list(demo.getId());
        assertEquals("COMPLETED", list.get(0).state());
        assertEquals("COMPLETED", list.get(1).state());
        assertEquals("UNLOCKED", list.get(2).state());
    }

    @Test
    void createsRealisticPlayersWhoseScoresAreAllDifferent() {
        players.findByUsernameIgnoreCase("demo").ifPresent(existing -> {
            jdbc.update("DELETE FROM player_session WHERE player_id = ?", existing.getId());
            attempts.deleteAll(attempts.findByPlayer_IdOrderByLevelNoAsc(existing.getId()));
            players.delete(existing);
            players.flush();
        });

        seed.run(null);

        List<String> scores = List.of("amara_silva", "liam_chen", "sofia_rossi", "noah_kim", "priya_nair", "mateo_garcia", "hana_sato", "omar_haddad").stream()
                .map(name -> {
                    Player player = players.findByUsernameIgnoreCase(name).orElseThrow();
                    List<PlayerLevel> done = attempts.findByPlayer_IdOrderByLevelNoAsc(player.getId());
                    return done.stream().mapToInt(attempt -> attempt.getPoints() + attempt.getBonusPoints()).sum() + "/"
                            + done.stream().mapToInt(PlayerLevel::getTotalTimeSec).sum() + "/"
                            + done.stream().mapToInt(PlayerLevel::getMistakes).sum();
                })
                .toList();

        assertEquals(8, scores.size());
        assertEquals(8, scores.stream().distinct().count(), "no two players share points, time and mistakes: " + scores);
    }
}
