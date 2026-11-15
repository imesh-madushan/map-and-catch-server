package com.uob.mapandcatch.service;

import com.uob.mapandcatch.client.country.Country;
import com.uob.mapandcatch.entity.GameRound;
import com.uob.mapandcatch.entity.PlayerLevel;
import com.uob.mapandcatch.entity.RoundGuess;
import com.uob.mapandcatch.enums.GameType;
import com.uob.mapandcatch.enums.RoundStatus;
import com.uob.mapandcatch.repository.GameRoundRepository;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.repository.RoundGuessRepository;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class CountryQuestionCleanup {
    private final GameRoundRepository rounds;
    private final RoundGuessRepository guesses;
    private final PlayerRepository players;
    private final EntityManager entityManager;

    @Transactional
    @Scheduled(fixedDelay = 60000)
    public void releaseStalePreparedRounds() {
        Instant cutoff = Instant.now().minus(GameRound.PREPARED_WINDOW);

        for (GameRound round : rounds.findByStatusAndPreparedAtBefore(RoundStatus.PREPARED, cutoff)) {
            players.findWithLockById(round.getPlayerLevel().getPlayer().getId()).orElseThrow();
            entityManager.refresh(round);

            // The player may have pressed Ready while we waited for the lock.
            if (round.getStatus() == RoundStatus.PREPARED) {
                round.release();
            }
        }
    }

    @Transactional
    @Scheduled(fixedDelay = 60000)
    public void purgeExpiredCountryContent() {
        // Country facts may have spent up to one day in the API client's cache.
        Instant cutoff = Instant.now().minus(Duration.ofDays(2)).plus(Duration.ofMinutes(2));

        // Rounds that were already purged are left out by the query, so this stays small.
        for (GameRound round : rounds.findByGameTypeAndPreparedAtBeforeAndAnswerDataNot(GameType.WORLD, cutoff, GameRound.PURGED_ANSWER)) {
            players.findWithLockById(round.getPlayerLevel().getPlayer().getId()).orElseThrow();
            entityManager.refresh(round);

            // Another request may have purged it while we waited for the player lock.
            if (round.getAnswerData().equals(GameRound.PURGED_ANSWER)) {
                continue;
            }

            if (round.getStatus() == RoundStatus.ACTIVE) {
                round.finish(RoundStatus.TIMED_OUT, round.getDeadlineAt());
                round.getPlayerLevel().loseHearts(PlayerLevel.WORLD_HEARTS_LOST, Instant.now());
            }

            round.purge();

            for (RoundGuess guess : guesses.findByRound_Id(round.getId())) {
                guess.setSubmittedAnswer("[expired]");
            }
        }
    }
}
