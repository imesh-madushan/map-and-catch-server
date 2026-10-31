package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.uob.mapandcatch.client.CountryApiClient;
import com.uob.mapandcatch.client.FishApiClient;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.GameRound;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.enums.BonusStatus;
import com.uob.mapandcatch.enums.GameType;
import com.uob.mapandcatch.enums.RoundStatus;
import com.uob.mapandcatch.repository.GameRoundRepository;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.service.BonusService;
import com.uob.mapandcatch.service.GameService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:readystep;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "mapandcatch.jwt.secret=01234567890123456789012345678901"
})
@Transactional
class ReadyStepTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired PlayerRepository players;
    @Autowired GameRoundRepository rounds;
    @Autowired GameService game;
    @Autowired BonusService bonus;

    @MockitoBean CountryApiClient countries;
    @MockitoBean FishApiClient fish;

    @BeforeEach
    void seed() {
        jdbc.update("INSERT INTO level (id, level_no, type, required_correct, seconds_per_round,"
                + " starting_hearts, base_points, time_bonus_points, bonus_after_correct,"
                + " created_at) VALUES (1,1,'NORMAL',3,40,5,50,50,2,CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO level (id, level_no, type, required_correct, seconds_per_round,"
                + " starting_hearts, base_points, time_bonus_points, bonus_after_correct,"
                + " created_at) VALUES (6,NULL,'BONUS',1,10,NULL,50,200,NULL,CURRENT_TIMESTAMP)");
        when(countries.countries()).thenReturn(List.of(
                new CountryApiClient.Country("Germany", "Berlin", "https://example.test/de.png"),
                new CountryApiClient.Country("France", "Paris", "https://example.test/fr.png"),
                new CountryApiClient.Country("Japan", "Tokyo", "https://example.test/jp.png"),
                new CountryApiClient.Country("Canada", "Ottawa", "https://example.test/ca.png")));
        when(fish.fetch()).thenReturn(new FishApiClient.FishQuestion("https://example.test/fish.png", 2, 3));
    }

    @Test
    void startPreparesQuestionWithoutTimerOrChoices() {
        Player player = players.save(new Player("prep", "Prep", "not-used-here"));

        ApiDtos.GameState state = game.start(player.getId(), 1);
        ApiDtos.Question question = state.question();

        assertEquals(RoundStatus.PREPARED, question.status());
        assertNotNull(question.imageUrl());
        assertNull(question.prompt());
        assertNull(question.shownAt());
        assertNull(question.deadlineAt());
        assertTrue(question.options().isEmpty());
        assertEquals(5, state.heartsRemaining());

        assertEquals(question.id(), game.start(player.getId(), 1).question().id());
    }

    @Test
    void readyStartsTimerAndRevealsChoicesOnlyOnce() {
        Player player = players.save(new Player("ready", "Ready", "not-used-here"));
        long roundId = game.start(player.getId(), 1).question().id();

        ApiDtos.Question started = game.ready(player.getId(), roundId).question();

        assertEquals(RoundStatus.ACTIVE, started.status());
        assertEquals(4, started.options().size());
        assertNotNull(started.prompt());
        assertEquals(started.shownAt().plusSeconds(40), started.deadlineAt());

        ApiDtos.Question again = game.ready(player.getId(), roundId).question();

        assertEquals(started.shownAt(), again.shownAt());
        assertEquals(started.deadlineAt(), again.deadlineAt());
    }

    @Test
    void practiceModeMarksTheAttempt() {
        Player player = players.save(new Player("practice", "Practice", "not-used-here"));

        assertFalse(game.start(player.getId(), 1).practice());
        game.reset(player.getId(), 1);
        game.start(player.getId(), 1);

        when(countries.isPractice()).thenReturn(true);
        assertTrue(game.reset(player.getId(), 1).practice());
    }

    @Test
    void answerBeforeReadyIsRejected() {
        Player player = players.save(new Player("early", "Early", "not-used-here"));
        long roundId = game.start(player.getId(), 1).question().id();

        assertThrows(ResponseStatusException.class,
                () -> game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(roundId, "Germany", "early-1")));
    }

    @Test
    void staleRoundIsReleasedWithoutLosingHearts() {
        Player player = players.save(new Player("stale", "Stale", "not-used-here"));
        long roundId = game.start(player.getId(), 1).question().id();
        makeStale(roundId);

        ApiDtos.GameState next = game.start(player.getId(), 1);

        assertEquals(RoundStatus.ABANDONED, rounds.findById(roundId).orElseThrow().getStatus());
        assertEquals(5, next.heartsRemaining());
        assertEquals(RoundStatus.PREPARED, next.question().status());
        assertNotEquals(roundId, next.question().id());
    }

    @Test
    void readyOnStaleRoundReleasesItWithoutTimer() {
        Player player = players.save(new Player("late", "Late", "not-used-here"));
        long roundId = game.start(player.getId(), 1).question().id();
        makeStale(roundId);

        ApiDtos.GameState state = game.ready(player.getId(), roundId);

        assertNull(state.question());
        assertEquals(5, state.heartsRemaining());
        assertEquals(RoundStatus.ABANDONED, rounds.findById(roundId).orElseThrow().getStatus());
    }

    @Test
    void preparedFishBonusCostsNothingAndSkipReleasesIt() {
        Player player = players.save(new Player("fishy", "Fishy", "not-used-here"));
        answerCorrectly(player);
        answerCorrectly(player);

        ApiDtos.GameState prepared = bonus.play(player.getId(), 1);
        long fishId = prepared.question().id();

        assertEquals(GameType.FISH_BONUS, prepared.question().gameType());
        assertEquals(RoundStatus.PREPARED, prepared.question().status());
        assertNotNull(prepared.question().imageUrl());
        assertEquals(BonusStatus.PENDING, prepared.bonusStatus());

        ApiDtos.GameState resumed = game.start(player.getId(), 1);
        assertEquals(5, resumed.heartsRemaining());
        assertEquals(fishId, resumed.question().id());

        assertEquals(fishId, bonus.play(player.getId(), 1).question().id());
        verify(fish, times(1)).fetch();

        ApiDtos.GameState skipped = bonus.skip(player.getId(), 1);
        assertNull(skipped.question());
        assertEquals(BonusStatus.DONE, skipped.bonusStatus());
        assertEquals(RoundStatus.ABANDONED, rounds.findById(fishId).orElseThrow().getStatus());
    }

    @Test
    void leavingFishAfterTheDeadlineStopsTheTimeAtTheDeadline() {
        Player player = players.save(new Player("slowleave", "Slow Leave", "not-used-here"));
        answerCorrectly(player);
        answerCorrectly(player);
        long fishId = bonus.play(player.getId(), 1).question().id();
        game.ready(player.getId(), fishId);
        GameRound round = rounds.findById(fishId).orElseThrow();
        Instant shown = Instant.now().minusSeconds(60);
        round.setShownAt(shown);
        round.setDeadlineAt(shown.plusSeconds(10));
        rounds.saveAndFlush(round);

        ApiDtos.GameState state = bonus.leave(player.getId(), 1);

        GameRound after = rounds.findById(fishId).orElseThrow();
        assertEquals(RoundStatus.TIMED_OUT, after.getStatus());
        assertEquals(after.getDeadlineAt(), after.getFinishedAt());
        assertEquals(3, state.heartsRemaining());
        assertEquals(BonusStatus.DONE, state.bonusStatus());
        assertTrue(state.totalTimeSec() < 30);
    }

    @Test
    void repeatedResetKeepsTheFreshAttempt() {
        Player player = players.save(new Player("reset", "Reset", "not-used-here"));
        long first = game.start(player.getId(), 1).attemptId();

        long fresh = game.reset(player.getId(), 1).attemptId();
        long repeated = game.reset(player.getId(), 1).attemptId();

        assertNotEquals(first, fresh);
        assertEquals(fresh, repeated);

        game.start(player.getId(), 1);
        long next = game.reset(player.getId(), 1).attemptId();

        assertNotEquals(fresh, next);
    }

    @Test
    void refreshDuringFishBonusReturnsTheSameRoundWithoutLosingHearts() {
        Player player = players.save(new Player("refresh", "Refresh", "not-used-here"));
        answerCorrectly(player);
        answerCorrectly(player);
        long fishId = bonus.play(player.getId(), 1).question().id();
        ApiDtos.Question started = game.ready(player.getId(), fishId).question();

        ApiDtos.GameState refreshed = game.start(player.getId(), 1);

        assertEquals(fishId, refreshed.question().id());
        assertEquals(RoundStatus.ACTIVE, refreshed.question().status());
        assertEquals(started.deadlineAt(), refreshed.question().deadlineAt());
        assertEquals(5, refreshed.heartsRemaining());
        assertEquals(BonusStatus.ACTIVE, refreshed.bonusStatus());
    }

    @Test
    void returningAfterTheFishDeadlineCostsTwoHeartsOnce() {
        Player player = players.save(new Player("expired", "Expired", "not-used-here"));
        answerCorrectly(player);
        answerCorrectly(player);
        long fishId = bonus.play(player.getId(), 1).question().id();
        game.ready(player.getId(), fishId);
        GameRound round = rounds.findById(fishId).orElseThrow();
        round.setDeadlineAt(Instant.now().minusSeconds(1));
        rounds.saveAndFlush(round);

        ApiDtos.GameState first = game.start(player.getId(), 1);
        ApiDtos.GameState second = game.start(player.getId(), 1);

        assertEquals(3, first.heartsRemaining());
        assertEquals(3, second.heartsRemaining());
        assertEquals(BonusStatus.DONE, first.bonusStatus());
        assertEquals(RoundStatus.TIMED_OUT, rounds.findById(fishId).orElseThrow().getStatus());
    }

    private void answerCorrectly(Player player) {
        ApiDtos.GameState state = game.start(player.getId(), 1);
        game.ready(player.getId(), state.question().id());
        game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(state.question().id(), answer(state.question().id()), UUID.randomUUID().toString()));
    }

    private void makeStale(long roundId) {
        GameRound round = rounds.findById(roundId).orElseThrow();
        round.setPreparedAt(Instant.now().minus(Duration.ofMinutes(6)));
        rounds.saveAndFlush(round);
    }

    private String answer(long roundId) {
        String json = rounds.findById(roundId).orElseThrow().getAnswerData();
        return json.substring(json.indexOf(':') + 2, json.length() - 2);
    }
}
