package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.uob.mapandcatch.client.country.CountryProvider;
import com.uob.mapandcatch.client.fish.FishProvider;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.service.AuthService;
import com.uob.mapandcatch.service.GameService;
import com.uob.mapandcatch.service.LeaderboardService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/** Playing a completed level again clears its points, and only what the new play earns counts. */
@IntegrationTest
@AutoConfigureMockMvc
class ReplayTests {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AuthService auth;
    @Autowired GameService game;
    @Autowired LeaderboardService leaderboard;

    @MockitoBean CountryProvider countries;
    @MockitoBean FishProvider fish;

    @BeforeEach
    void countries() {
        when(countries.countries()).thenReturn(AnswerFlow.COUNTRIES);
    }

    private record Player(long id, String token) {}

    private Player newPlayer() {
        ApiDtos.Token token = auth.register(new ApiDtos.Register("rp" + UUID.randomUUID().toString().substring(0, 8), "Replayer", "password123"));
        return new Player(token.playerId(), token.token());
    }

    private void finish(Player player, int level, int points, int bonus) {
        jdbc.update(
                "UPDATE player_level SET status = 'COMPLETED', points = ?, bonus_points = ?, completed_at = CURRENT_TIMESTAMP "
                        + "WHERE player_id = ? AND level_no = ? AND status = 'IN_PROGRESS'",
                points, bonus, player.id(), level);
    }

    private long points(Player player) {
        return leaderboard.list(null).stream().filter(entry -> entry.playerId() == player.id()).mapToLong(ApiDtos.LeaderboardEntry::points).sum();
    }

    @Test
    void replayClearsTheOldPointsAndStartsAFreshAttempt() throws Exception {
        Player player = newPlayer();
        game.start(player.id(), 1);
        finish(player, 1, 300, 100);
        assertEquals(400, points(player));

        mvc.perform(post("/levels/1/replay")
                        .header("Authorization", "Bearer " + player.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmClear\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.points").value(0))
                .andExpect(jsonPath("$.bonusPoints").value(0))
                .andExpect(jsonPath("$.heartsRemaining").value(5));

        assertEquals(0, points(player), "the finished attempt no longer counts");
        assertEquals(
                1, jdbc.queryForObject("SELECT count(*) FROM player_level WHERE player_id = ? AND status = 'RESET'", Integer.class, player.id()));

        finish(player, 1, 120, 0);
        assertEquals(120, points(player), "only the new play counts");
    }

    @Test
    void replayNeedsTheConfirmation() throws Exception {
        Player player = newPlayer();
        game.start(player.id(), 1);
        finish(player, 1, 300, 0);

        mvc.perform(post("/levels/1/replay")
                        .header("Authorization", "Bearer " + player.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmClear\":false}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/levels/1/replay").header("Authorization", "Bearer " + player.token())).andExpect(status().isBadRequest());

        assertEquals(300, points(player));
    }

    @Test
    void aLevelThatWasNeverFinishedCannotBeReplayed() {
        Player player = newPlayer();

        assertThrows(ResponseStatusException.class, () -> game.replay(player.id(), 1));
        assertThrows(ResponseStatusException.class, () -> game.replay(player.id(), 2));
    }

    @Test
    void replayWaitsWhileAnotherLevelIsInProgress() {
        Player player = newPlayer();
        game.start(player.id(), 1);
        finish(player, 1, 300, 0);
        game.start(player.id(), 2);

        ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> game.replay(player.id(), 1));

        assertEquals(409, error.getStatusCode().value());
        assertEquals(300, points(player));
    }

    @Test
    void repeatingTheReplayReturnsTheSameFreshAttempt() {
        Player player = newPlayer();
        game.start(player.id(), 1);
        finish(player, 1, 300, 0);

        long first = game.replay(player.id(), 1).attemptId();
        long again = game.replay(player.id(), 1).attemptId();

        assertEquals(first, again);
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM player_level WHERE player_id = ?", Integer.class, player.id()));
    }
}
