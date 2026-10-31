package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.uob.mapandcatch.client.CountryApiClient;
import com.uob.mapandcatch.client.FishApiClient;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.GameRound;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.enums.RoundStatus;
import com.uob.mapandcatch.repository.GameRoundRepository;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.service.AuthService;
import com.uob.mapandcatch.service.BonusService;
import com.uob.mapandcatch.service.GameService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:gameflow;DB_CLOSE_DELAY=-1",
            "spring.datasource.username=sa",
            "spring.datasource.password=",
            "spring.flyway.enabled=false",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "mapandcatch.jwt.secret=01234567890123456789012345678901"
        })
@Transactional
@AutoConfigureMockMvc
class GameFlowTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired PlayerRepository players;
    @Autowired GameRoundRepository rounds;
    @Autowired GameService game;
    @Autowired BonusService bonus;
    @Autowired AuthService auth;
    @Autowired JwtDecoder decoder;
    @Autowired MockMvc mvc;

    @MockitoBean CountryApiClient countries;
    @MockitoBean FishApiClient fish;

    @BeforeEach
    void seed() {
        jdbc.update(
                "INSERT INTO level (id, level_no, type, required_correct, seconds_per_round,"
                        + " starting_hearts, base_points, time_bonus_points, bonus_after_correct,"
                        + " created_at) VALUES (1,1,'NORMAL',3,40,5,50,50,2,CURRENT_TIMESTAMP)");
        jdbc.update(
                "INSERT INTO level (id, level_no, type, required_correct, seconds_per_round,"
                        + " starting_hearts, base_points, time_bonus_points, bonus_after_correct,"
                        + " created_at) VALUES"
                        + " (6,NULL,'BONUS',1,10,NULL,50,200,NULL,CURRENT_TIMESTAMP)");
        when(countries.countries())
                .thenReturn(
                        List.of(
                                new CountryApiClient.Country(
                                        "Germany", "Berlin", "https://example.test/de.png"),
                                new CountryApiClient.Country(
                                        "France", "Paris", "https://example.test/fr.png"),
                                new CountryApiClient.Country(
                                        "Japan", "Tokyo", "https://example.test/jp.png"),
                                new CountryApiClient.Country(
                                        "Canada", "Ottawa", "https://example.test/ca.png")));
        when(fish.fetch())
                .thenReturn(new FishApiClient.FishQuestion("https://example.test/fish.png", 2, 3));
    }

    @Test
    void wrongAnswerThenBonusLeaveCostsHeartsOnce() {
        Player player = players.save(new Player("tester", "Tester", "not-used-here"));
        ApiDtos.GameState state = game.start(player.getId(), 1);
        assertNotNull(state.question());
        state = game.ready(player.getId(), state.question().id());
        String correct = answer(state.question().id());
        String wrong =
                state.question().options().stream()
                        .filter(choice -> !choice.equals(correct))
                        .findFirst()
                        .orElseThrow();
        ApiDtos.AnswerResult mistake =
                game.answerWorld(
                        player.getId(), new ApiDtos.WorldAnswer(state.question().id(), wrong, "wrong-1"));
        assertEquals(4, mistake.state().heartsRemaining());
        assertEquals(state.question().id(), mistake.state().question().id());
        game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(state.question().id(), correct, "right-1"));

        state = game.start(player.getId(), 1);
        state = game.ready(player.getId(), state.question().id());
        game.answerWorld(
                player.getId(),
                new ApiDtos.WorldAnswer(state.question().id(), answer(state.question().id()), "right-2"));
        state = bonus.play(player.getId(), 1);
        assertEquals(4, state.heartsRemaining());
        state = game.ready(player.getId(), state.question().id());
        assertEquals("ACTIVE", state.bonusStatus().name());
        state = bonus.leave(player.getId(), 1);
        assertEquals(2, state.heartsRemaining());
        assertEquals("DONE", state.bonusStatus().name());
        state = game.start(player.getId(), 1);
        assertEquals(2, state.heartsRemaining());
        assertEquals(
                1,
                rounds.findAll().stream()
                        .filter(r -> r.getStatus() == RoundStatus.ABANDONED)
                        .count());
    }

    @Test
    void registrationIssuesUsableToken() {
        ApiDtos.Token token =
                auth.register(new ApiDtos.Register("newplayer", "New Player", "password123"));
        assertEquals(token.playerId(), Long.parseLong(decoder.decode(token.token()).getSubject()));
        assertEquals(
                token.playerId(),
                auth.login(new ApiDtos.Login("newplayer", "password123")).playerId());
    }

    @Test
    void protectedControllerReadsVerifiedPlayerIdentity() throws Exception {
        ApiDtos.Token token =
                auth.register(new ApiDtos.Register("api-player", "API Player", "password123"));
        mvc.perform(get("/me").header("Authorization", "Bearer " + token.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(token.playerId()))
                .andExpect(jsonPath("$.username").value("api-player"));
        mvc.perform(get("/me").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredWorldRoundCostsOneHeartOnlyOnce() {
        Player player = players.save(new Player("timer", "Timer", "not-used-here"));
        ApiDtos.GameState first = game.start(player.getId(), 1);
        game.ready(player.getId(), first.question().id());
        GameRound round = rounds.findById(first.question().id()).orElseThrow();
        round.setDeadlineAt(Instant.now().minusSeconds(1));
        rounds.saveAndFlush(round);
        ApiDtos.GameState resumed = game.start(player.getId(), 1);
        assertEquals(4, resumed.heartsRemaining());
        assertNull(resumed.question());
        assertEquals(RoundStatus.TIMED_OUT, round.getStatus());
        ApiDtos.GameState next = game.start(player.getId(), 1);
        assertEquals(4, next.heartsRemaining());
        assertNotEquals(first.question().id(), next.question().id());
    }

    private String answer(long roundId) {
        GameRound round = rounds.findById(roundId).orElseThrow();
        String json = round.getAnswerData();
        return json.substring(json.indexOf(':') + 2, json.length() - 2);
    }
}
