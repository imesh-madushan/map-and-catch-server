package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import com.uob.mapandcatch.client.CountryProvider;
import com.uob.mapandcatch.client.FishProvider;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.service.GameService;
import com.uob.mapandcatch.service.LeaderboardService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

// No @Transactional here: the leaderboard must work with no open session, like a real request.
@IntegrationTest
class LeaderboardTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired PlayerRepository players;
    @Autowired GameService game;
    @Autowired LeaderboardService leaderboard;

    @MockitoBean CountryProvider countries;
    @MockitoBean FishProvider fish;

    @BeforeEach
    void seed() {
        clean();
        when(countries.countries()).thenReturn(List.of(
                new CountryProvider.Country("Germany", "Berlin", "https://example.test/de.png"),
                new CountryProvider.Country("France", "Paris", "https://example.test/fr.png"),
                new CountryProvider.Country("Japan", "Tokyo", "https://example.test/jp.png"),
                new CountryProvider.Country("Canada", "Ottawa", "https://example.test/ca.png")));
    }

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM round_guess");
        jdbc.update("DELETE FROM game_round");
        jdbc.update("DELETE FROM player_level");
        jdbc.update("DELETE FROM login_history");
        jdbc.update("DELETE FROM player_session");
        jdbc.update("DELETE FROM player");
    }

    @Test
    void ranksPlayersByTotalPointsAndSkipsResetAndPracticeAttempts() {
        Player anna = startLevelOne("anna", "Anna", 100, 50);
        Player ben = startLevelOne("ben", "Ben", 120, 0);
        Player cara = startLevelOne("cara", "Cara", 999, 0);
        Player dana = startLevelOne("dana", "Dana", 500, 0);
        jdbc.update("UPDATE player_level SET status = 'RESET', reset_at = CURRENT_TIMESTAMP WHERE player_id = ?", cara.getId());
        jdbc.update("UPDATE player_level SET practice = TRUE WHERE player_id = ?", dana.getId());

        List<ApiDtos.LeaderboardEntry> overall = leaderboard.list(null);
        assertEquals(2, overall.size());
        assertEquals("Anna", overall.get(0).displayName());
        assertEquals(1, overall.get(0).rank());
        assertEquals(2, overall.get(1).rank());
        assertEquals(150, overall.get(0).points());
        assertEquals(1, overall.get(0).levelNo(), "the overall ranking shows the highest level reached");
        assertEquals("Ben", overall.get(1).displayName());
        assertEquals(120, overall.get(1).points());

        List<ApiDtos.LeaderboardEntry> levelOne = leaderboard.list(1);
        assertEquals(2, levelOne.size());
        assertEquals(1, levelOne.get(0).levelNo());
        assertEquals(anna.getId(), levelOne.get(0).playerId());
        assertEquals(ben.getId(), levelOne.get(1).playerId());

        assertEquals(0, leaderboard.list(2).size());
    }

    @Test
    void equalPointsAreBrokenByTimeThenMistakesAndFullTiesShareARank() {
        startLevelOne("anna", "Anna", 300, 0, 400, 2);
        startLevelOne("ben", "Ben", 300, 0, 350, 5);
        startLevelOne("cara", "Cara", 300, 0, 350, 1);
        startLevelOne("dana", "Dana", 300, 0, 350, 1);
        startLevelOne("eli", "Eli", 200, 0, 10, 0);

        List<ApiDtos.LeaderboardEntry> overall = leaderboard.list(null);

        assertEquals(List.of("Cara", "Dana", "Ben", "Anna", "Eli"),
                overall.stream().map(ApiDtos.LeaderboardEntry::displayName).toList());
        assertEquals(List.of(1, 1, 3, 4, 5),
                overall.stream().map(ApiDtos.LeaderboardEntry::rank).toList());
        assertEquals(350, overall.get(0).totalTimeSec());
        assertEquals(1, overall.get(0).mistakes());
    }

    @Test
    void overallShowsTheHighestLevelReachedAndTheLevelListRunsFromHighToLow() {
        Player anna = startLevelOne("anna", "Anna", 100, 0);
        jdbc.update("UPDATE player_level SET status = 'COMPLETED', completed_at = CURRENT_TIMESTAMP WHERE player_id = ?", anna.getId());
        game.start(anna.getId(), 2);
        startLevelOne("ben", "Ben", 50, 0);

        List<ApiDtos.LeaderboardEntry> overall = leaderboard.list(null);

        assertEquals(2, overall.stream().filter(entry -> entry.playerId() == anna.getId()).findFirst().orElseThrow().levelNo());
        assertEquals(1, overall.stream().filter(entry -> entry.displayName().equals("Ben")).findFirst().orElseThrow().levelNo());
        assertEquals(List.of(2, 1), leaderboard.levelsWithScores());
    }

    @Test
    void aLevelOutsideTheRangeIsRefused() {
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> leaderboard.list(0));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> leaderboard.list(1001));
        assertEquals(0, leaderboard.list(999).size());
    }

    private Player startLevelOne(String username, String displayName, int points, int bonus) {
        return startLevelOne(username, displayName, points, bonus, 0, 0);
    }

    private Player startLevelOne(String username, String displayName, int points, int bonus, int seconds, int mistakes) {
        Player player = players.save(new Player(username, displayName, "not-used-here"));
        game.start(player.getId(), 1);
        jdbc.update("UPDATE player_level SET points = ?, bonus_points = ?, total_time_sec = ?, mistakes = ? WHERE player_id = ?",
                points, bonus, seconds, mistakes, player.getId());
        return player;
    }
}
