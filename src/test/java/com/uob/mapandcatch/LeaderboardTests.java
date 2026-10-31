package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import com.uob.mapandcatch.client.CountryApiClient;
import com.uob.mapandcatch.client.FishApiClient;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.service.GameService;
import com.uob.mapandcatch.service.LeaderboardService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

// No @Transactional here: the leaderboard must work with no open session, like a real request.
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:leaderboard;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "mapandcatch.jwt.secret=01234567890123456789012345678901"
})
class LeaderboardTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired PlayerRepository players;
    @Autowired GameService game;
    @Autowired LeaderboardService leaderboard;

    @MockitoBean CountryApiClient countries;
    @MockitoBean FishApiClient fish;

    @BeforeEach
    void seed() {
        jdbc.update("INSERT INTO level (id, level_no, type, required_correct, seconds_per_round,"
                + " starting_hearts, base_points, time_bonus_points, bonus_after_correct,"
                + " created_at) VALUES (1,1,'NORMAL',3,40,5,50,50,2,CURRENT_TIMESTAMP)");
        when(countries.countries()).thenReturn(List.of(
                new CountryApiClient.Country("Germany", "Berlin", "https://example.test/de.png"),
                new CountryApiClient.Country("France", "Paris", "https://example.test/fr.png"),
                new CountryApiClient.Country("Japan", "Tokyo", "https://example.test/jp.png"),
                new CountryApiClient.Country("Canada", "Ottawa", "https://example.test/ca.png")));
    }

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM round_guess");
        jdbc.update("DELETE FROM game_round");
        jdbc.update("DELETE FROM player_level");
        jdbc.update("DELETE FROM player");
        jdbc.update("DELETE FROM level");
    }

    @Test
    void ranksPlayersByTotalPointsAndSkipsResetAndPracticeAttempts() {
        Player anna = startLevelOne("anna", "Anna", 100, 50);
        Player ben = startLevelOne("ben", "Ben", 120, 0);
        Player cara = startLevelOne("cara", "Cara", 999, 0);
        Player dana = startLevelOne("dana", "Dana", 500, 0);
        jdbc.update("UPDATE player_level SET status = 'RESET' WHERE player_id = ?", cara.getId());
        jdbc.update("UPDATE player_level SET practice = TRUE WHERE player_id = ?", dana.getId());

        List<ApiDtos.LeaderboardEntry> overall = leaderboard.list(null);
        assertEquals(2, overall.size());
        assertEquals("Anna", overall.get(0).displayName());
        assertEquals(150, overall.get(0).points());
        assertEquals(0, overall.get(0).levelNo());
        assertEquals("Ben", overall.get(1).displayName());
        assertEquals(120, overall.get(1).points());

        List<ApiDtos.LeaderboardEntry> levelOne = leaderboard.list(1);
        assertEquals(2, levelOne.size());
        assertEquals(1, levelOne.get(0).levelNo());
        assertEquals(anna.getId(), levelOne.get(0).playerId());
        assertEquals(ben.getId(), levelOne.get(1).playerId());

        assertEquals(0, leaderboard.list(2).size());
    }

    private Player startLevelOne(String username, String displayName, int points, int bonus) {
        Player player = players.save(new Player(username, displayName, "not-used-here"));
        game.start(player.getId(), 1);
        jdbc.update("UPDATE player_level SET points = ?, bonus_points = ? WHERE player_id = ?",
                points, bonus, player.getId());
        return player;
    }
}
