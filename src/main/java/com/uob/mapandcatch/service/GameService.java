package com.uob.mapandcatch.service;

import com.uob.mapandcatch.client.FishApiClient;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.*;
import com.uob.mapandcatch.enums.*;
import com.uob.mapandcatch.repository.*;
import com.uob.mapandcatch.rules.GameRules;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class GameService {
    private static final List<AttemptStatus> LIVE = List.of(AttemptStatus.IN_PROGRESS, AttemptStatus.COMPLETED);
    private static final int WORLD_HEARTS_LOST = 1;
    private static final int BONUS_HEARTS_LOST = 2;

    private final PlayerRepository players;
    private final PlayerLevelRepository attempts;
    private final GameRoundRepository rounds;
    private final RoundGuessRepository guesses;
    private final LevelService levels;
    private final WorldQuestionService world;
    private final FishApiClient fish;
    private final ObjectMapper json;

    @Transactional
    public ApiDtos.GameState start(long playerId, int levelNo) {
        Player player = lockedPlayer(playerId);
        PlayerLevel attempt = attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, LIVE)
                .orElseGet(() -> beginAttempt(player, levelNo));

        if (attempt.getStatus() == AttemptStatus.COMPLETED) {
            return state(attempt);
        }

        Optional<GameRound> open = activeRound(attempt);
        if (open.isPresent()) {
            settleOpenRound(attempt, open.get());
            return state(attempt);
        }

        if (attempt.getStatus() == AttemptStatus.IN_PROGRESS
                && attempt.getBonusStatus() != BonusStatus.PENDING) {
            createWorld(attempt);
        }

        return state(attempt);
    }

    @Transactional
    public ApiDtos.AnswerResult answerWorld(long playerId, ApiDtos.WorldAnswer input) {
        GameRound round = ownedActiveRound(playerId, input.roundId(), GameType.WORLD);
        PlayerLevel attempt = round.getPlayerLevel();
        Instant now = Instant.now();

        if (!now.isBefore(round.getDeadlineAt())) {
            finish(round, RoundStatus.TIMED_OUT, round.getDeadlineAt());
            GameRules.loseHearts(attempt, WORLD_HEARTS_LOST, now);
            return new ApiDtos.AnswerResult(false, WORLD_HEARTS_LOST, 0, state(attempt));
        }

        if (!options(round).contains(input.choice())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid choice");
        }

        boolean correct = input.choice().equals(answer(round, "choice"));
        int lost = 0;
        int gained = 0;

        if (correct) {
            gained = GameRules.points(attempt.getLevel(), round, now);
            attempt.setPoints(attempt.getPoints() + gained);
            attempt.setCorrectCount(attempt.getCorrectCount() + 1);
            finish(round, RoundStatus.COMPLETED, now);

            if (attempt.getCorrectCount() >= attempt.getLevel().getRequiredCorrect()) {
                attempt.setStatus(AttemptStatus.COMPLETED);
                attempt.setCompletedAt(now);
            }
            else if (attempt.getBonusStatus() == BonusStatus.NONE && attempt.getCorrectCount() >= attempt.getLevel().getBonusAfterCorrect()) {
                attempt.setBonusStatus(attempt.getHeartsRemaining() >= BONUS_HEARTS_LOST ?
                        BonusStatus.PENDING : BonusStatus.DONE);
            }
        }
        else {
            lost = WORLD_HEARTS_LOST;
            GameRules.loseHearts(attempt, lost, now);

            if (attempt.getStatus() == AttemptStatus.RESET) {
                finish(round, RoundStatus.ABANDONED, now);
            }
        }

        RoundGuess roundGuess = new RoundGuess(round, input.choice(), correct, lost, gained, now);
        guesses.save(roundGuess);
        return new ApiDtos.AnswerResult(correct, lost, gained, state(attempt));
    }

    @Transactional
    public ApiDtos.GameState playBonus(long playerId, int levelNo) {
        PlayerLevel attempt = activeAttempt(playerId, levelNo);

        if (attempt.getBonusStatus() != BonusStatus.PENDING || attempt.getHeartsRemaining() < BONUS_HEARTS_LOST) {
            throw conflict("Bonus is not available");
        }

        FishApiClient.FishQuestion question = fish.fetch();
        Instant now = Instant.now();
        GameRound gameRound = new GameRound(
                attempt,
                nextRoundNo(attempt),
                GameType.FISH_BONUS,
                QuestionType.FISH_COUNT,
                "Count the fish and chests",
                question.imageUrl(),
                "{}",
                json.writeValueAsString(Map.of("fish", question.fish(), "chest", question.chest())),
                now,
                now.plusSeconds(levels.bonusSettings().getSecondsPerRound()));

        rounds.save(gameRound);
        attempt.setBonusStatus(BonusStatus.ACTIVE);
        return state(attempt);
    }

    @Transactional
    public ApiDtos.GameState skipBonus(long playerId, int levelNo) {
        PlayerLevel attempt = activeAttempt(playerId, levelNo);

        if (attempt.getBonusStatus() != BonusStatus.PENDING) {
            throw conflict("No pending bonus");
        }

        attempt.setBonusStatus(BonusStatus.DONE);
        return state(attempt);
    }

    @Transactional
    public ApiDtos.AnswerResult answerFish(long playerId, ApiDtos.FishAnswer input) {
        GameRound round = ownedActiveRound(playerId, input.roundId(), GameType.FISH_BONUS);
        PlayerLevel attempt = round.getPlayerLevel();
        Instant now = Instant.now();

        boolean inTime = now.isBefore(round.getDeadlineAt());
        boolean correct = inTime && input.fish().toString().equals(answer(round, "fish"))
                && input.chest().toString().equals(answer(round, "chest"));
        int lost = correct ? 0 : BONUS_HEARTS_LOST;
        int gained = correct ? GameRules.points(levels.bonusSettings(), round, now) : 0;

        finish(round,
                inTime ? RoundStatus.COMPLETED : RoundStatus.TIMED_OUT,
                inTime ? now : round.getDeadlineAt());

        attempt.setBonusStatus(BonusStatus.DONE);

        if (correct) {
            attempt.setBonusPoints(attempt.getBonusPoints() + gained);
        }
        else {
            GameRules.loseHearts(attempt, lost, now);
        }

        RoundGuess roundGuess = new RoundGuess(round, input.fish() + "," + input.chest(), correct, lost, gained, now);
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
        finish(round, RoundStatus.ABANDONED, now);
        attempt.setBonusStatus(BonusStatus.DONE);
        GameRules.loseHearts(attempt, BONUS_HEARTS_LOST, now);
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

        activeRound(old).ifPresent(round -> finish(round, RoundStatus.ABANDONED, Instant.now()));

        if (old.getStatus() != AttemptStatus.RESET) {
            old.setStatus(AttemptStatus.RESET);
            old.setResetAt(Instant.now());
            attempts.saveAndFlush(old);
        }

        return state(attempts.save(new PlayerLevel(player, levels.settings(levelNo), levelNo)));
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

        PlayerLevel playerLevel = new PlayerLevel(player, levels.settings(levelNo), levelNo);
        return attempts.save(playerLevel);
    }

    private PlayerLevel findResettable(long playerId, int levelNo) {
        return attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, LIVE)
                .or(() -> attempts.findFirstByPlayer_IdAndLevelNoAndStatusOrderByIdDesc(playerId, levelNo, AttemptStatus.RESET))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Level attempt missing"));
    }

    private GameRound ownedActiveRound(long playerId, long roundId, GameType type) {
        lockedPlayer(playerId);
        GameRound round = rounds.findById(roundId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        if (!round.getPlayerLevel().getPlayer().getId().equals(playerId) ||
                round.getGameType() != type ||
                round.getStatus() != RoundStatus.ACTIVE ||
                round.getPlayerLevel().getStatus() != AttemptStatus.IN_PROGRESS) {
                    throw conflict("Round is no longer active");
        }

        return round;
    }

    private Optional<GameRound> activeRound(PlayerLevel attempt) {
        return rounds.findFirstByPlayerLevel_IdAndStatus(attempt.getId(), RoundStatus.ACTIVE);
    }

    private int nextRoundNo(PlayerLevel attempt) {
        return (int) rounds.countByPlayerLevel_Id(attempt.getId()) + 1;
    }

    private void settleOpenRound(PlayerLevel attempt, GameRound round) {
        Instant now = Instant.now();

        if (round.getGameType() == GameType.FISH_BONUS) {
            finish(round, RoundStatus.ABANDONED, now);
            attempt.setBonusStatus(BonusStatus.DONE);
            GameRules.loseHearts(attempt, BONUS_HEARTS_LOST, now);
        }
        else if (!now.isBefore(round.getDeadlineAt())) {
            finish(round, RoundStatus.TIMED_OUT, round.getDeadlineAt());
            GameRules.loseHearts(attempt, WORLD_HEARTS_LOST, now);
        }
    }

    private void createWorld(PlayerLevel attempt) {
        int roundNo = nextRoundNo(attempt);
        PreparedQuestion question = world.prepare(attempt.getLevelNo(), roundNo);
        Instant now = Instant.now();

        GameRound gameRound = new GameRound(
                attempt,
                roundNo,
                question.gameType(),
                question.questionType(),
                question.prompt(),
                question.imageUrl(),
                json.writeValueAsString(question.options()),
                question.answerJson(),
                now,
                now.plusSeconds(attempt.getLevel().getSecondsPerRound()));
        rounds.save(gameRound);
    }

    private void finish(GameRound round, RoundStatus status, Instant when) {
        if (round.getStatus() != RoundStatus.ACTIVE) {
            return;
        }

        round.setStatus(status);
        round.setFinishedAt(when);
        long elapsed = Math.max(0, Duration.between(round.getShownAt(), when).toSeconds());
        PlayerLevel attempt = round.getPlayerLevel();
        attempt.setTotalTimeSec(attempt.getTotalTimeSec() + (int) Math.min(elapsed, Integer.MAX_VALUE - attempt.getTotalTimeSec()));
    }

    private String answer(GameRound round, String key) {
        return json.readTree(round.getAnswerData()).path(key).asText();
    }

    private List<String> options(GameRound round) {
        return json.readerForListOf(String.class).readValue(round.getQuestionData());
    }

    private ApiDtos.GameState state(PlayerLevel attempt) {
        ApiDtos.Question question = activeRound(attempt).map(this::question).orElse(null);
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
                question);
    }

    private ApiDtos.Question question(GameRound round) {
        return new ApiDtos.Question(
                round.getId(),
                round.getGameType(),
                round.getQuestionType(),
                round.getPrompt(),
                round.getImageUrl(),
                round.getGameType() == GameType.WORLD ? options(round) : List.of(),
                round.getShownAt(),
                round.getDeadlineAt());
    }
}
