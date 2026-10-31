package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

import com.uob.mapandcatch.client.CountryApiClient;
import com.uob.mapandcatch.client.FishApiClient;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.GameRound;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.enums.RoundStatus;
import com.uob.mapandcatch.repository.GameRoundRepository;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.service.CountryQuestionCleanup;
import com.uob.mapandcatch.service.GameService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@IntegrationTest
@Transactional
class CountryQuestionCleanupTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired PlayerRepository players;
    @Autowired GameRoundRepository rounds;
    @Autowired GameService game;
    @Autowired CountryQuestionCleanup cleanup;

    @MockitoBean CountryApiClient countries;
    @MockitoBean FishApiClient fish;

    @BeforeEach
    void seed() {
        when(countries.countries()).thenReturn(List.of(
                new CountryApiClient.Country("Germany", "Berlin", "https://example.test/de.png"),
                new CountryApiClient.Country("France", "Paris", "https://example.test/fr.png"),
                new CountryApiClient.Country("Japan", "Tokyo", "https://example.test/jp.png"),
                new CountryApiClient.Country("Canada", "Ottawa", "https://example.test/ca.png")));
    }

    @Test
    void oldOpenRoundIsTimedOutAndPurgedOnlyOnce() {
        Player player = players.save(new Player("old", "Old", "not-used-here"));
        ApiDtos.GameState first = game.start(player.getId(), 1);
        game.ready(player.getId(), first.question().id());
        GameRound round = rounds.findById(first.question().id()).orElseThrow();
        Instant shown = Instant.now().minus(Duration.ofDays(3));
        round.setPreparedAt(shown);
        round.setShownAt(shown);
        round.setDeadlineAt(shown.plusSeconds(40));
        rounds.saveAndFlush(round);

        cleanup.purgeExpiredCountryContent();

        assertEquals(RoundStatus.TIMED_OUT, round.getStatus());
        assertEquals("Expired country question", round.getPrompt());
        assertEquals("{}", round.getAnswerData());
        assertNull(round.getImageUrl());
        assertEquals(4, round.getPlayerLevel().getHeartsRemaining());

        cleanup.purgeExpiredCountryContent();

        assertEquals(4, round.getPlayerLevel().getHeartsRemaining());
    }

    @Test
    void unstartedRoundIsReleasedAfterTheWindow() {
        Player stale = players.save(new Player("stale", "Stale", "not-used-here"));
        Player fresh = players.save(new Player("recent", "Recent", "not-used-here"));
        long staleId = game.start(stale.getId(), 1).question().id();
        long freshId = game.start(fresh.getId(), 1).question().id();
        GameRound round = rounds.findById(staleId).orElseThrow();
        round.setPreparedAt(Instant.now().minus(Duration.ofMinutes(6)));
        rounds.saveAndFlush(round);

        cleanup.releaseStalePreparedRounds();

        assertEquals(RoundStatus.ABANDONED, round.getStatus());
        assertEquals(5, round.getPlayerLevel().getHeartsRemaining());
        assertEquals(RoundStatus.PREPARED, rounds.findById(freshId).orElseThrow().getStatus());
    }

    @Test
    void recentRoundIsLeftAlone() {
        Player player = players.save(new Player("fresh", "Fresh", "not-used-here"));
        ApiDtos.GameState first = game.start(player.getId(), 1);

        cleanup.purgeExpiredCountryContent();

        GameRound round = rounds.findById(first.question().id()).orElseThrow();
        assertEquals(RoundStatus.PREPARED, round.getStatus());
        assertEquals(5, round.getPlayerLevel().getHeartsRemaining());
    }
}
