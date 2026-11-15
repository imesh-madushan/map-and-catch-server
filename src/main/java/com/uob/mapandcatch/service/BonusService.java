package com.uob.mapandcatch.service;

import com.uob.mapandcatch.client.fish.FishProvider;
import com.uob.mapandcatch.client.fish.FishQuestion;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.*;
import com.uob.mapandcatch.enums.*;
import com.uob.mapandcatch.repository.*;
import com.uob.mapandcatch.service.GameSupport.Plan;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/** The optional Fish bonus: play, skip, answer and leave. */
@Service
@RequiredArgsConstructor
public class BonusService {
    private final GameRoundRepository rounds;
    private final RoundGuessRepository guesses;
    private final LevelService levels;
    private final FishProvider fish;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final GameSupport support;

    public ApiDtos.GameState play(long playerId, int levelNo) {
        Plan plan = tx.execute(status -> planPlay(playerId, levelNo));

        if (plan.done() != null) {
            return plan.done();
        }

        // The Fish API can be slow, so it is called outside any transaction and player lock.
        FishQuestion question = fish.fetch();
        return tx.execute(status -> savePlay(playerId, levelNo, question));
    }

    @Transactional
    public ApiDtos.GameState skip(long playerId, int levelNo) {
        PlayerLevel attempt = support.activeAttempt(playerId, levelNo);

        if (attempt.getBonusStatus() != BonusStatus.PENDING) {
            throw GameSupport.conflict("No pending bonus");
        }

        support.preparedRound(attempt).ifPresent(GameRound::release);
        attempt.finishBonus();
        return support.state(attempt);
    }

    @Transactional
    public ApiDtos.AnswerResult answer(long playerId, ApiDtos.FishAnswer input) {
        GameRound round = support.ownedRound(playerId, input.roundId());
        Optional<ApiDtos.AnswerResult> repeated = support.repeatedAnswer(round, input.requestId());

        if (repeated.isPresent()) {
            return repeated.get();
        }

        support.requireActive(round, GameType.FISH_BONUS);
        PlayerLevel attempt = round.getPlayerLevel();
        Instant now = Instant.now();

        boolean inTime = !round.hasExpired(now);
        boolean correct = inTime && input.fish().toString().equals(support.answer(round, "fish"))
                && input.chest().toString().equals(support.answer(round, "chest"));
        int lost = correct ? 0 : PlayerLevel.BONUS_HEARTS_LOST;
        int gained = correct ? levels.bonusSettings().pointsFor(round.getShownAt(), now) : 0;

        round.finish(inTime ? RoundStatus.COMPLETED : RoundStatus.TIMED_OUT, inTime ? now : round.getDeadlineAt());
        attempt.finishBonus();

        if (correct) {
            attempt.addBonusPoints(gained);
        }
        else {
            attempt.loseHearts(lost, now);
        }

        RoundGuess roundGuess = new RoundGuess(round, input.fish() + "," + input.chest(), correct, lost, gained, now, input.requestId());
        guesses.save(roundGuess);
        return new ApiDtos.AnswerResult(correct, lost, gained, support.state(attempt));
    }

    @Transactional
    public ApiDtos.GameState leave(long playerId, int levelNo) {
        PlayerLevel attempt = support.activeAttempt(playerId, levelNo);
        GameRound round = support.activeRound(attempt)
                .filter(open -> open.getGameType() == GameType.FISH_BONUS)
                .orElseThrow(() -> GameSupport.conflict("No active bonus"));
        Instant now = Instant.now();

        // A leave that arrives after the deadline counts as a timeout, so time stops at the deadline.
        if (round.hasExpired(now)) {
            round.finish(RoundStatus.TIMED_OUT, round.getDeadlineAt());
        }
        else {
            round.finish(RoundStatus.ABANDONED, now);
        }

        attempt.finishBonus();
        attempt.loseHearts(PlayerLevel.BONUS_HEARTS_LOST, now);
        return support.state(attempt);
    }

    private Plan planPlay(long playerId, int levelNo) {
        PlayerLevel attempt = support.activeAttempt(playerId, levelNo);

        if (attempt.getBonusStatus() != BonusStatus.PENDING || attempt.getHeartsRemaining() < PlayerLevel.BONUS_HEARTS_LOST) {
            throw GameSupport.conflict("Bonus is not available");
        }

        Optional<GameRound> prepared = support.preparedRound(attempt);
        if (prepared.isPresent() && !prepared.get().isStale()) {
            return new Plan(support.state(attempt), 0);
        }

        prepared.ifPresent(GameRound::release);
        return new Plan(null, 0);
    }

    private ApiDtos.GameState savePlay(long playerId, int levelNo, FishQuestion question) {
        PlayerLevel attempt = support.activeAttempt(playerId, levelNo);

        // Something may have changed while the image was loading, so check again.
        if (attempt.getBonusStatus() != BonusStatus.PENDING
                || attempt.getHeartsRemaining() < PlayerLevel.BONUS_HEARTS_LOST
                || support.preparedRound(attempt).isPresent()) {
            return support.state(attempt);
        }

        GameRound gameRound = new GameRound(
                attempt,
                support.nextRoundNo(attempt),
                GameType.FISH_BONUS,
                QuestionType.FISH_COUNT,
                "Count the fish and chests",
                question.imageUrl(),
                "{}",
                json.writeValueAsString(Map.of("fish", question.fish(), "chest", question.chest())),
                Instant.now());

        rounds.save(gameRound);
        return support.state(attempt);
    }
}
