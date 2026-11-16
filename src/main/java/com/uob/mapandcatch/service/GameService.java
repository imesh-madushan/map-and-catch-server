package com.uob.mapandcatch.service;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.*;
import com.uob.mapandcatch.enums.*;
import com.uob.mapandcatch.repository.*;
import com.uob.mapandcatch.service.GameSupport.Plan;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The World Explorer flow: start, ready, answer and reset. The Fish bonus lives in BonusService. */
@Service
@RequiredArgsConstructor
public class GameService {
    private static final List<AttemptStatus> LIVE = List.of(AttemptStatus.IN_PROGRESS, AttemptStatus.COMPLETED);

    private final PlayerLevelRepository attempts;
    private final GameRoundRepository rounds;
    private final RoundGuessRepository guesses;
    private final LevelService levels;
    private final WorldQuestionService world;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final GameSupport support;

    public ApiDtos.GameState start(long playerId, int levelNo) {
        Plan plan = tx.execute(status -> planStart(playerId, levelNo));

        if (plan.done() != null) {
            return plan.done();
        }

        // The country API can be slow, so it is called outside any transaction and player lock.
        PreparedQuestion question = world.prepare(levelNo, plan.roundNo());
        return tx.execute(status -> saveQuestion(playerId, levelNo, plan.roundNo(), question));
    }

    /**
     * Check the round availability and start the round instantly.
     * If the round is already active, then return the current state.
     */
    @Transactional
    public ApiDtos.GameState ready(long playerId, long roundId) {
        GameRound round = support.ownedRound(playerId, roundId);
        PlayerLevel attempt = round.getPlayerLevel();

        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
            throw GameSupport.conflict("Round is no longer active");
        }

        if (round.getStatus() == RoundStatus.ACTIVE) {
            return support.state(attempt);
        }

        if (round.getStatus() != RoundStatus.PREPARED) {
            throw GameSupport.conflict("Round is no longer available");
        }

        if (round.isStale()) {
            round.release();
            return support.state(attempt);
        }

        boolean bonus = round.getGameType() == GameType.FISH_BONUS;
        int seconds = bonus ? levels.bonusSettings().getSecondsPerRound() : attempt.getLevel().getSecondsPerRound();
        round.start(Instant.now(), seconds);

        if (bonus) {
            attempt.startBonus();
        }

        return support.state(attempt);
    }

    @Transactional
    public ApiDtos.AnswerResult answerWorld(long playerId, ApiDtos.WorldAnswer input) {
        GameRound round = support.ownedRound(playerId, input.roundId());
        Optional<ApiDtos.AnswerResult> repeated = support.repeatedAnswer(round, input.requestId());

        if (repeated.isPresent()) {
            return repeated.get();
        }

        support.requireActive(round, GameType.WORLD);
        PlayerLevel attempt = round.getPlayerLevel();
        Instant now = Instant.now();

        if (round.hasExpired(now)) {
            round.finish(RoundStatus.TIMED_OUT, round.getDeadlineAt());
            attempt.loseHearts(PlayerLevel.WORLD_HEARTS_LOST, now);
            guesses.save(new RoundGuess(round, input.choice(), false, PlayerLevel.WORLD_HEARTS_LOST, 0, now, input.requestId()));
            return new ApiDtos.AnswerResult(false, PlayerLevel.WORLD_HEARTS_LOST, 0, support.state(attempt));
        }

        if (!support.options(round).contains(input.choice())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid choice");
        }

        boolean correct = input.choice().equals(support.answer(round, "choice"));
        int lost = 0;
        int gained = 0;

        if (correct) {
            gained = attempt.getLevel().pointsFor(round.getShownAt(), now);
            round.finish(RoundStatus.COMPLETED, now);
            attempt.recordCorrectAnswer(gained, now);
        }
        else {
            lost = PlayerLevel.WORLD_HEARTS_LOST;
            attempt.loseHearts(lost, now);

            if (attempt.getStatus() == AttemptStatus.RESET) {
                round.finish(RoundStatus.ABANDONED, now);
            }
        }

        RoundGuess roundGuess = new RoundGuess(round, input.choice(), correct, lost, gained, now, input.requestId());
        guesses.save(roundGuess);
        return new ApiDtos.AnswerResult(correct, lost, gained, support.state(attempt));
    }

    /**
     * Reset a level attempt, abandoning any open round and clearing the points of the finished attempt.
     */
    @Transactional
    public ApiDtos.GameState reset(long playerId, int levelNo) {
        Player player = support.lockedPlayer(playerId);
        PlayerLevel old = findResettable(playerId, levelNo);

        if (old.getStatus() == AttemptStatus.COMPLETED) {
            throw GameSupport.conflict("Completed levels cannot be restarted");
        }

        // Nothing was played on this attempt yet, so a repeated reset changes nothing.
        if (old.getStatus() == AttemptStatus.IN_PROGRESS && rounds.countByPlayerLevel_Id(old.getId()) == 0) {
            return support.state(old);
        }

        attempts.findByPlayer_IdAndStatus(playerId, AttemptStatus.IN_PROGRESS)
                .filter(other -> !other.getId().equals(old.getId()))
                .ifPresent(other -> {
                    throw GameSupport.conflict("Another level is in progress");
                });

        support.activeRound(old).ifPresent(round -> round.finish(RoundStatus.ABANDONED, Instant.now()));
        support.preparedRound(old).ifPresent(GameRound::release);

        if (old.getStatus() != AttemptStatus.RESET) {
            old.reset(Instant.now());
            attempts.saveAndFlush(old);
        }

        return support.state(newAttempt(player, levelNo));
    }

    /**
     * Plays a completed level again. The finished attempt becomes RESET, so its points leave the player's total and the
     * leaderboard, and only what the new attempt earns counts.
     */
    @Transactional
    public ApiDtos.GameState replay(long playerId, int levelNo) {
        Player player = support.lockedPlayer(playerId);
        PlayerLevel current = attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, LIVE)
                .orElseThrow(() -> GameSupport.conflict("Only a completed level can be played again"));

        if (current.getStatus() == AttemptStatus.IN_PROGRESS) {
            // A repeated request, the replay already started and nothing was played on it yet.
            if (rounds.countByPlayerLevel_Id(current.getId()) == 0) {
                return support.state(current);
            }

            throw GameSupport.conflict("Only a completed level can be played again");
        }

        attempts.findByPlayer_IdAndStatus(playerId, AttemptStatus.IN_PROGRESS)
                .ifPresent(other -> {
                    throw GameSupport.conflict("Another level is in progress");
                });

        current.reset(Instant.now());
        attempts.saveAndFlush(current);
        return support.state(newAttempt(player, levelNo));
    }

    /**
     * The plan for starting a level is to find the player's attempt, and if it is in progress, check whether there is
     */
    private Plan planStart(long playerId, int levelNo) {
        Player player = support.lockedPlayer(playerId);
        PlayerLevel attempt = attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, LIVE)
                .orElseGet(() -> beginAttempt(player, levelNo));

        if (attempt.getStatus() == AttemptStatus.COMPLETED) {
            return new Plan(support.state(attempt), 0);
        }

        Optional<GameRound> open = support.activeRound(attempt);
        if (open.isPresent()) {
            settleOpenRound(attempt, open.get());
            return new Plan(support.state(attempt), 0);
        }

        Optional<GameRound> prepared = support.preparedRound(attempt);
        if (prepared.isPresent() && !prepared.get().isStale()) {
            return new Plan(support.state(attempt), 0);
        }

        prepared.ifPresent(GameRound::release);

        if (attempt.getStatus() == AttemptStatus.IN_PROGRESS
                && attempt.getBonusStatus() != BonusStatus.PENDING) {
            return new Plan(null, support.nextRoundNo(attempt));
        }

        return new Plan(support.state(attempt), 0);
    }

    private ApiDtos.GameState saveQuestion(long playerId, int levelNo, int roundNo, PreparedQuestion question) {
        support.lockedPlayer(playerId);
        PlayerLevel attempt = attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, LIVE)
                .orElseThrow(() -> GameSupport.conflict("No active level"));

        // Something may have changed while the question was loading. The next start call decides again.
        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS
                || attempt.getBonusStatus() == BonusStatus.PENDING
                || support.activeRound(attempt).isPresent()
                || support.preparedRound(attempt).isPresent()
                || support.nextRoundNo(attempt) != roundNo) {
            return support.state(attempt);
        }

        GameRound gameRound = new GameRound(
                attempt,
                roundNo,
                question.gameType(),
                question.questionType(),
                question.prompt(),
                question.imageUrl(),
                json.writeValueAsString(question.options()),
                question.answerJson(),
                Instant.now());

        rounds.save(gameRound);
        return support.state(attempt);
    }

    /**
     * If the round is still open, and the player has not answered it yet, then it is settled as timed out and the player,
     * if it is a World round, loses hearts. If it is a Fish bonus, the player loses hearts and the bonus is finished.
     */
    private void settleOpenRound(PlayerLevel attempt, GameRound round) {
        Instant now = Instant.now();

        // A refresh or reopened page just returns the running round, the timer keeps running.
        if (!round.hasExpired(now)) {
            return;
        }

        round.finish(RoundStatus.TIMED_OUT, round.getDeadlineAt());

        if (round.getGameType() == GameType.FISH_BONUS) {
            attempt.finishBonus();
            attempt.loseHearts(PlayerLevel.BONUS_HEARTS_LOST, now);
        }
        else {
            attempt.loseHearts(PlayerLevel.WORLD_HEARTS_LOST, now);
        }
    }

    /**
     * Get the player's attempt for the level, creating a new one if needed. If the previous level is not completed, or
     * another level is in progress, then throw 409 error.
     */
    private PlayerLevel beginAttempt(Player player, int levelNo) {
        if (levelNo > 1 && !attempts.existsByPlayer_IdAndLevelNoAndStatus(
                player.getId(), levelNo - 1, AttemptStatus.COMPLETED)) {
            throw GameSupport.conflict("Complete the previous level first");
        }

        attempts.findByPlayer_IdAndStatus(player.getId(), AttemptStatus.IN_PROGRESS)
                .ifPresent(other -> {
                    throw GameSupport.conflict("Another level is in progress");
                });

        return newAttempt(player, levelNo);
    }

    private PlayerLevel newAttempt(Player player, int levelNo) {
        return attempts.save(new PlayerLevel(player, levels.settings(levelNo), levelNo));
    }


    private PlayerLevel findResettable(long playerId, int levelNo) {
        return attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, LIVE)
                .or(() -> attempts.findFirstByPlayer_IdAndLevelNoAndStatusOrderByIdDesc(playerId, levelNo, AttemptStatus.RESET))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Level attempt missing"));
    }
}
