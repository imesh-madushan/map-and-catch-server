package com.uob.mapandcatch.service;

import com.uob.mapandcatch.entity.GameRound;
import com.uob.mapandcatch.entity.PlayerLevel;
import com.uob.mapandcatch.entity.RoundGuess;
import com.uob.mapandcatch.enums.GameType;
import com.uob.mapandcatch.enums.RoundStatus;
import com.uob.mapandcatch.repository.GameRoundRepository;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.repository.RoundGuessRepository;
import com.uob.mapandcatch.rules.GameRules;

import jakarta.persistence.EntityManager;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

@Service
public class CountryQuestionCleanup {

    private final GameRoundRepository rounds;

    private final RoundGuessRepository guesses;

    private final PlayerRepository players;

    private final EntityManager entityManager;

    public CountryQuestionCleanup(
            GameRoundRepository rounds,
            RoundGuessRepository guesses,
            PlayerRepository players,
            EntityManager entityManager) {
        this.rounds = rounds;
        this.guesses = guesses;
        this.players = players;
        this.entityManager = entityManager;
    }

    @Transactional
    @Scheduled(fixedDelay = 60000)
    public void purgeExpiredCountryContent() {
        // Country facts may have spent up to one day in the API client's cache.
        Instant cutoff = Instant.now().minus(Duration.ofDays(2)).plus(Duration.ofMinutes(2));
        for (GameRound round : rounds.findByGameTypeAndShownAtBefore(GameType.WORLD, cutoff)) {
            if (round.getAnswerData().equals("{}")) {
                continue;
            }
            players.findWithLockById(round.getPlayerLevel().getPlayer().getId()).orElseThrow();
            entityManager.refresh(round);
            if (round.getAnswerData().equals("{}")) {
                continue;
            }
            if (round.getStatus() == RoundStatus.ACTIVE) {
                PlayerLevel attempt = round.getPlayerLevel();
                round.setStatus(RoundStatus.TIMED_OUT);
                round.setFinishedAt(round.getDeadlineAt());
                attempt.setTotalTimeSec(
                        attempt.getTotalTimeSec()
                                + (int)
                                        Duration.between(round.getShownAt(), round.getDeadlineAt())
                                                .toSeconds());
                GameRules.loseHearts(attempt, 1, Instant.now());
            }
            round.setPrompt("Expired country question");
            round.setImageUrl(null);
            round.setQuestionData("[]");
            round.setAnswerData("{}");
            for (RoundGuess guess : guesses.findByRound_Id(round.getId())) {
                guess.setSubmittedAnswer("[expired]");
            }
        }
    }
}
