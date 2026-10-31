package com.uob.mapandcatch.service;

import com.uob.mapandcatch.client.FishApiClient;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.*;
import com.uob.mapandcatch.enums.*;
import com.uob.mapandcatch.repository.*;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class GameService {
    private static final List<AttemptStatus> LIVE = List.of(AttemptStatus.IN_PROGRESS, AttemptStatus.COMPLETED);

    private final PlayerRepository players;
    private final PlayerLevelRepository attempts;
    private final GameRoundRepository rounds;
    private final RoundGuessRepository guesses;
    private final LevelService levels;
    private final WorldQuestionService world;
    private final FishApiClient fish;
    private final ObjectMapper json;
    private final TransactionTemplate tx;

    public ApiDtos.GameState start(long playerId, int levelNo) {
        Plan plan = tx.execute(status -> planStart(playerId, levelNo));

        if (plan.done() != null) {
            return plan.done();
        }

        // The country API can be slow, so it is called outside any transaction and player lock.
        PreparedQuestion question = world.prepare(levelNo, plan.roundNo());
        return tx.execute(status -> saveQuestion(playerId, levelNo, plan.roundNo(), question));
    }

    @Transactional
    public ApiDtos.GameState ready(long playerId, long roundId) {
        GameRound round = ownedRound(playerId, roundId);
        PlayerLevel attempt = round.getPlayerLevel();

        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
            throw conflict("Round is no longer active");
        }

        if (round.getStatus() == RoundStatus.ACTIVE) {
            return state(attempt);
        }

        if (round.getStatus() != RoundStatus.PREPARED) {
            throw conflict("Round is no longer available");
        }

        if (round.isStale()) {
            round.release();
            return state(attempt);
        }

        boolean bonus = round.getGameType() == GameType.FISH_BONUS;
        int seconds = bonus ? levels.bonusSettings().getSecondsPerRound() : attempt.getLevel().getSecondsPerRound();
        round.start(Instant.now(), seconds);

        if (bonus) {
            attempt.startBonus();
        }

        return state(attempt);
    }

    @Transactional
    public ApiDtos.AnswerResult answerWorld(long playerId, ApiDtos.WorldAnswer input) {
        GameRound round = ownedRound(playerId, input.roundId());
        Optional<ApiDtos.AnswerResult> repeated = repeatedAnswer(round, input.requestId());

        if (repeated.isPresent()) {
            return repeated.get();
        }

        requireActive(round, GameType.WORLD);
        PlayerLevel attempt = round.getPlayerLevel();
        Instant now = Instant.now();

        if (round.hasExpired(now)) {
            round.finish(RoundStatus.TIMED_OUT, round.getDeadlineAt());
            attempt.loseHearts(PlayerLevel.WORLD_HEARTS_LOST, now);
            guesses.save(new RoundGuess(round, input.choice(), false, PlayerLevel.WORLD_HEARTS_LOST, 0, now, input.requestId()));
            return new ApiDtos.AnswerResult(false, PlayerLevel.WORLD_HEARTS_LOST, 0, state(attempt));
        }

        if (!options(round).contains(input.choice())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid choice");
        }

        boolean correct = input.choice().equals(answer(round, "choice"));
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
        return new ApiDtos.AnswerResult(correct, lost, gained, state(attempt));
    }

    public ApiDtos.GameState playBonus(long playerId, int levelNo) {
        Plan plan = tx.execute(status -> planBonus(playerId, levelNo));

        if (plan.done() != null) {
            return plan.done();
        }

        // Same as start: the Fish API is called outside any transaction and player lock.
        FishApiClient.FishQuestion question = fish.fetch();
        return tx.execute(status -> saveBonus(playerId, levelNo, question));
    }

    @Transactional
    public ApiDtos.GameState skipBonus(long playerId, int levelNo) {
        PlayerLevel attempt = activeAttempt(playerId, levelNo);

        if (attempt.getBonusStatus() != BonusStatus.PENDING) {
            throw conflict("No pending bonus");
        }

        preparedRound(attempt).ifPresent(GameRound::release);
        attempt.finishBonus();
        return state(attempt);
    }

    @Transactional
    public ApiDtos.AnswerResult answerFish(long playerId, ApiDtos.FishAnswer input) {
        GameRound round = ownedRound(playerId, input.roundId());
        Optional<ApiDtos.AnswerResult> repeated = repeatedAnswer(round, input.requestId());

        if (repeated.isPresent()) {
            return repeated.get();
        }

        requireActive(round, GameType.FISH_BONUS);
        PlayerLevel attempt = round.getPlayerLevel();
        Instant now = Instant.now();

        boolean inTime = !round.hasExpired(now);
        boolean correct = inTime && input.fish().toString().equals(answer(round, "fish"))
                && input.chest().toString().equals(answer(round, "chest"));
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
        return new ApiDtos.AnswerResult(correct, lost, gained, state(attempt));
    }

    @Transactional
    public ApiDtos.GameState leaveBonus(long playerId, int levelNo) {
        PlayerLevel attempt = activeAttempt(playerId, levelNo);
        GameRound round = activeRound(attempt)
                        .filter(open -> open.getGameType() == GameType.FISH_BONUS)
                        .orElseThrow(() -> conflict("No active bonus"));
        Instant now = Instant.now();
        round.finish(RoundStatus.ABANDONED, now);
        attempt.finishBonus();
        attempt.loseHearts(PlayerLevel.BONUS_HEARTS_LOST, now);
        return state(attempt);
    }

    @Transactional
    public ApiDtos.GameState reset(long playerId, int levelNo) {
        Player player = lockedPlayer(playerId);
        PlayerLevel old = findResettable(playerId, levelNo);

        if (old.getStatus() == AttemptStatus.COMPLETED) {
            throw conflict("Completed levels cannot be restarted");
        }

        attempts.findByPlayer_IdAndStatus(playerId, AttemptStatus.IN_PROGRESS)
                .filter(other -> !other.getId().equals(old.getId()))
                .ifPresent(other -> {
                            throw conflict("Another level is in progress");
                });

        activeRound(old).ifPresent(round -> round.finish(RoundStatus.ABANDONED, Instant.now()));
        preparedRound(old).ifPresent(GameRound::release);

        if (old.getStatus() != AttemptStatus.RESET) {
            old.reset(Instant.now());
            attempts.saveAndFlush(old);
        }

        return state(newAttempt(player, levelNo));
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private Player lockedPlayer(long id) {
        return players.findWithLockById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private PlayerLevel activeAttempt(long playerId, int levelNo) {
        lockedPlayer(playerId);
        return attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, List.of(AttemptStatus.IN_PROGRESS))
                .orElseThrow(() -> conflict("No active level"));
    }

    private PlayerLevel beginAttempt(Player player, int levelNo) {
        if (levelNo > 1 && !attempts.existsByPlayer_IdAndLevelNoAndStatus(
                player.getId(), levelNo - 1, AttemptStatus.COMPLETED)) {
            throw conflict("Complete the previous level first");
        }

        attempts.findByPlayer_IdAndStatus(player.getId(), AttemptStatus.IN_PROGRESS)
                .ifPresent(other -> {
                            throw conflict("Another level is in progress");
                });

        return newAttempt(player, levelNo);
    }

    private PlayerLevel newAttempt(Player player, int levelNo) {
        return attempts.save(new PlayerLevel(player, levels.settings(levelNo), levelNo, world.isPractice()));
    }

    private PlayerLevel findResettable(long playerId, int levelNo) {
        return attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, LIVE)
                .or(() -> attempts.findFirstByPlayer_IdAndLevelNoAndStatusOrderByIdDesc(playerId, levelNo, AttemptStatus.RESET))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Level attempt missing"));
    }

    private GameRound ownedRound(long playerId, long roundId) {
        lockedPlayer(playerId);
        GameRound round = rounds.findById(roundId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        if (!round.getPlayerLevel().getPlayer().getId().equals(playerId)) {
            throw conflict("Round is no longer active");
        }

        return round;
    }

    private void requireActive(GameRound round, GameType type) {
        if (round.getGameType() != type
                || round.getStatus() != RoundStatus.ACTIVE
                || round.getPlayerLevel().getStatus() != AttemptStatus.IN_PROGRESS) {
            throw conflict("Round is no longer active");
        }
    }

    private Optional<ApiDtos.AnswerResult> repeatedAnswer(GameRound round, String requestId) {
        return guesses.findByRound_IdAndRequestId(round.getId(), requestId)
                .map(guess -> new ApiDtos.AnswerResult(
                        guess.isCorrect(), guess.getHeartsLost(), guess.getPointsEarned(), state(round.getPlayerLevel())));
    }

    private Optional<GameRound> activeRound(PlayerLevel attempt) {
        return rounds.findFirstByPlayerLevel_IdAndStatus(attempt.getId(), RoundStatus.ACTIVE);
    }

    private Optional<GameRound> preparedRound(PlayerLevel attempt) {
        return rounds.findFirstByPlayerLevel_IdAndStatus(attempt.getId(), RoundStatus.PREPARED);
    }

    private int nextRoundNo(PlayerLevel attempt) {
        return (int) rounds.countByPlayerLevel_Id(attempt.getId()) + 1;
    }

    private void settleOpenRound(PlayerLevel attempt, GameRound round) {
        Instant now = Instant.now();

        if (round.getGameType() == GameType.FISH_BONUS) {
            round.finish(RoundStatus.ABANDONED, now);
            attempt.finishBonus();
            attempt.loseHearts(PlayerLevel.BONUS_HEARTS_LOST, now);
        }
        else if (round.hasExpired(now)) {
            round.finish(RoundStatus.TIMED_OUT, round.getDeadlineAt());
            attempt.loseHearts(PlayerLevel.WORLD_HEARTS_LOST, now);
        }
    }

    private Plan planStart(long playerId, int levelNo) {
        Player player = lockedPlayer(playerId);
        PlayerLevel attempt = attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, LIVE)
                .orElseGet(() -> beginAttempt(player, levelNo));

        if (attempt.getStatus() == AttemptStatus.COMPLETED) {
            return new Plan(state(attempt), 0);
        }

        Optional<GameRound> open = activeRound(attempt);
        if (open.isPresent()) {
            settleOpenRound(attempt, open.get());
            return new Plan(state(attempt), 0);
        }

        Optional<GameRound> prepared = preparedRound(attempt);
        if (prepared.isPresent() && !prepared.get().isStale()) {
            return new Plan(state(attempt), 0);
        }

        prepared.ifPresent(GameRound::release);

        if (attempt.getStatus() == AttemptStatus.IN_PROGRESS
                && attempt.getBonusStatus() != BonusStatus.PENDING) {
            return new Plan(null, nextRoundNo(attempt));
        }

        return new Plan(state(attempt), 0);
    }

    private ApiDtos.GameState saveQuestion(long playerId, int levelNo, int roundNo, PreparedQuestion question) {
        lockedPlayer(playerId);
        PlayerLevel attempt = attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, LIVE)
                .orElseThrow(() -> conflict("No active level"));

        // Something may have changed while the question was loading. The next start call decides again.
        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS
                || attempt.getBonusStatus() == BonusStatus.PENDING
                || activeRound(attempt).isPresent()
                || preparedRound(attempt).isPresent()
                || nextRoundNo(attempt) != roundNo) {
            return state(attempt);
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
        return state(attempt);
    }

    private Plan planBonus(long playerId, int levelNo) {
        PlayerLevel attempt = activeAttempt(playerId, levelNo);

        if (attempt.getBonusStatus() != BonusStatus.PENDING || attempt.getHeartsRemaining() < PlayerLevel.BONUS_HEARTS_LOST) {
            throw conflict("Bonus is not available");
        }

        Optional<GameRound> prepared = preparedRound(attempt);
        if (prepared.isPresent() && !prepared.get().isStale()) {
            return new Plan(state(attempt), 0);
        }

        prepared.ifPresent(GameRound::release);
        return new Plan(null, 0);
    }

    private ApiDtos.GameState saveBonus(long playerId, int levelNo, FishApiClient.FishQuestion question) {
        PlayerLevel attempt = activeAttempt(playerId, levelNo);

        // Something may have changed while the image was loading, so check again.
        if (attempt.getBonusStatus() != BonusStatus.PENDING
                || attempt.getHeartsRemaining() < PlayerLevel.BONUS_HEARTS_LOST
                || preparedRound(attempt).isPresent()) {
            return state(attempt);
        }

        GameRound gameRound = new GameRound(
                attempt,
                nextRoundNo(attempt),
                GameType.FISH_BONUS,
                QuestionType.FISH_COUNT,
                "Count the fish and chests",
                question.imageUrl(),
                "{}",
                json.writeValueAsString(Map.of("fish", question.fish(), "chest", question.chest())),
                Instant.now());

        rounds.save(gameRound);
        return state(attempt);
    }

    private String answer(GameRound round, String key) {
        return json.readTree(round.getAnswerData()).path(key).asText();
    }

    private List<String> options(GameRound round) {
        return json.readerForListOf(String.class).readValue(round.getQuestionData());
    }

    private ApiDtos.GameState state(PlayerLevel attempt) {
        ApiDtos.Question question = activeRound(attempt)
                .or(() -> preparedRound(attempt))
                .map(this::question)
                .orElse(null);
        return new ApiDtos.GameState(
                attempt.getId(),
                attempt.getLevelNo(),
                attempt.getStatus(),
                attempt.getHeartsRemaining(),
                attempt.getCorrectCount(),
                attempt.getLevel().getRequiredCorrect(),
                attempt.getMistakes(),
                attempt.getPoints(),
                attempt.getBonusPoints(),
                attempt.getTotalTimeSec(),
                attempt.getBonusStatus(),
                attempt.getCompletedAt(),
                attempt.isPractice(),
                question);
    }

    private ApiDtos.Question question(GameRound round) {
        if (round.getStatus() == RoundStatus.PREPARED) {
            // Only the image is sent before Ready, so the player cannot read the question early.
            return new ApiDtos.Question(
                    round.getId(),
                    round.getGameType(),
                    round.getQuestionType(),
                    round.getStatus(),
                    null,
                    round.getImageUrl(),
                    List.of(),
                    null,
                    null);
        }

        return new ApiDtos.Question(
                round.getId(),
                round.getGameType(),
                round.getQuestionType(),
                round.getStatus(),
                round.getPrompt(),
                round.getImageUrl(),
                round.getGameType() == GameType.WORLD ? options(round) : List.of(),
                round.getShownAt(),
                round.getDeadlineAt());
    }

    private record Plan(ApiDtos.GameState done, int roundNo) {}
}
