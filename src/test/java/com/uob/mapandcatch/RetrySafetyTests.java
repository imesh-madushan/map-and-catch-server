package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.uob.mapandcatch.client.country.Country;
import com.uob.mapandcatch.client.country.CountryProvider;
import com.uob.mapandcatch.client.fish.FishProvider;
import com.uob.mapandcatch.client.fish.FishQuestion;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.GameRound;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.enums.AttemptStatus;
import com.uob.mapandcatch.repository.GameRoundRepository;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.repository.RoundGuessRepository;
import com.uob.mapandcatch.service.BonusService;
import com.uob.mapandcatch.service.GameService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@IntegrationTest
@Transactional
class RetrySafetyTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired PlayerRepository players;
    @Autowired GameRoundRepository rounds;
    @Autowired RoundGuessRepository guesses;
    @Autowired GameService game;
    @Autowired BonusService bonus;

    @MockitoBean CountryProvider countries;
    @MockitoBean FishProvider fish;

    @BeforeEach
    void seed() {
        when(countries.countries()).thenReturn(List.of(
                new Country("Germany", "Berlin", "https://example.test/de.png"),
                new Country("France", "Paris", "https://example.test/fr.png"),
                new Country("Japan", "Tokyo", "https://example.test/jp.png"),
                new Country("Canada", "Ottawa", "https://example.test/ca.png")));
        when(fish.fetch()).thenReturn(new FishQuestion("https://example.test/fish.png", 2, 3));
    }

    @Test
    void retriedWrongAnswerCostsOneHeartButANewGuessStillCounts() {
        Player player = players.save(new Player("wrong", "Wrong", "not-used-here"));
        ApiDtos.Question question = startAndReady(player);
        String wrong = wrongChoice(question);

        ApiDtos.AnswerResult first = game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(question.id(), wrong, "req-1"));
        ApiDtos.AnswerResult retry = game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(question.id(), wrong, "req-1"));

        assertEquals(4, first.state().heartsRemaining());
        assertEquals(4, retry.state().heartsRemaining());
        assertEquals(first.heartsLost(), retry.heartsLost());
        assertEquals(1, guesses.findByRound_Id(question.id()).size());

        ApiDtos.AnswerResult next = game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(question.id(), wrong, "req-2"));

        assertEquals(3, next.state().heartsRemaining());
        assertEquals(2, guesses.findByRound_Id(question.id()).size());
    }

    @Test
    void retriedCorrectAnswerAfterTheRoundClosedReturnsTheSameResult() {
        Player player = players.save(new Player("right", "Right", "not-used-here"));
        ApiDtos.Question question = startAndReady(player);
        String right = answer(question.id());

        ApiDtos.AnswerResult first = game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(question.id(), right, "req-1"));
        ApiDtos.AnswerResult retry = game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(question.id(), right, "req-1"));

        assertTrue(retry.correct());
        assertEquals(first.pointsEarned(), retry.pointsEarned());
        assertEquals(first.state().points(), retry.state().points());
        assertEquals(1, first.state().correctCount());
        assertEquals(1, retry.state().correctCount());
    }

    @Test
    void retriedFinalAnswerStillWorksAfterTheLevelIsCompleted() {
        Player player = players.save(new Player("final", "Final", "not-used-here"));
        answerCorrectly(player, "req-1");
        answerCorrectly(player, "req-2");
        bonus.skip(player.getId(), 1);
        ApiDtos.Question last = startAndReady(player);

        ApiDtos.AnswerResult first = game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(last.id(), answer(last.id()), "req-3"));
        ApiDtos.AnswerResult retry = game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(last.id(), answer(last.id()), "req-3"));

        assertEquals(AttemptStatus.COMPLETED, first.state().status());
        assertEquals(AttemptStatus.COMPLETED, retry.state().status());
        assertEquals(first.pointsEarned(), retry.pointsEarned());
        assertEquals(first.state().points(), retry.state().points());
    }

    @Test
    void retriedLateAnswerCostsOneHeartOnce() {
        Player player = players.save(new Player("late", "Late", "not-used-here"));
        ApiDtos.Question question = startAndReady(player);
        GameRound round = rounds.findById(question.id()).orElseThrow();
        round.setDeadlineAt(Instant.now().minusSeconds(1));
        rounds.saveAndFlush(round);

        ApiDtos.AnswerResult first = game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(question.id(), "Germany", "req-1"));
        ApiDtos.AnswerResult retry = game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(question.id(), "Germany", "req-1"));

        assertEquals(4, first.state().heartsRemaining());
        assertEquals(4, retry.state().heartsRemaining());
        assertEquals(1, retry.heartsLost());
    }

    @Test
    void retriedFishAnswerCostsTwoHeartsOnce() {
        Player player = players.save(new Player("fish", "Fish", "not-used-here"));
        answerCorrectly(player, "req-1");
        answerCorrectly(player, "req-2");
        ApiDtos.Question offer = bonus.play(player.getId(), 1).question();
        game.ready(player.getId(), offer.id());

        ApiDtos.AnswerResult first = bonus.answer(player.getId(), new ApiDtos.FishAnswer(offer.id(), 0, 0, "fish-1"));
        ApiDtos.AnswerResult retry = bonus.answer(player.getId(), new ApiDtos.FishAnswer(offer.id(), 0, 0, "fish-1"));

        assertEquals(3, first.state().heartsRemaining());
        assertEquals(3, retry.state().heartsRemaining());
        assertEquals(2, retry.heartsLost());
        assertEquals(1, guesses.findByRound_Id(offer.id()).size());
    }

    @Test
    void anotherPlayerCannotReplayARequestId() {
        Player owner = players.save(new Player("owner", "Owner", "not-used-here"));
        Player other = players.save(new Player("other", "Other", "not-used-here"));
        ApiDtos.Question question = startAndReady(owner);
        game.answerWorld(owner.getId(), new ApiDtos.WorldAnswer(question.id(), answer(question.id()), "req-1"));

        assertThrows(ResponseStatusException.class,
                () -> game.answerWorld(other.getId(), new ApiDtos.WorldAnswer(question.id(), "Germany", "req-1")));
    }

    private ApiDtos.Question startAndReady(Player player) {
        long roundId = game.start(player.getId(), 1).question().id();
        return game.ready(player.getId(), roundId).question();
    }

    private void answerCorrectly(Player player, String requestId) {
        ApiDtos.Question question = startAndReady(player);
        game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(question.id(), answer(question.id()), requestId));
    }

    private String wrongChoice(ApiDtos.Question question) {
        String right = answer(question.id());
        return question.options().stream().filter(option -> !option.equals(right)).findFirst().orElseThrow();
    }

    private String answer(long roundId) {
        String json = rounds.findById(roundId).orElseThrow().getAnswerData();
        return json.substring(json.indexOf(':') + 2, json.length() - 2);
    }
}
