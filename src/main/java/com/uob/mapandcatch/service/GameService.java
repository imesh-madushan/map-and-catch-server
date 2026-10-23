package com.uob.mapandcatch.service;

import com.uob.mapandcatch.client.FishApiClient;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.*;
import com.uob.mapandcatch.enums.*;
import com.uob.mapandcatch.repository.*;
import com.uob.mapandcatch.rules.GameRules;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Service
public class GameService {

    private static final List<AttemptStatus> LIVE =
            Arrays.asList(AttemptStatus.IN_PROGRESS, AttemptStatus.COMPLETED);

    private final PlayerRepository players;

    private final PlayerLevelRepository attempts;

    private final GameRoundRepository rounds;

    private final RoundGuessRepository guesses;

    private final LevelService levels;

    private final WorldQuestionService world;

    private final FishApiClient fish;

    private final ObjectMapper json;

    public GameService(
            PlayerRepository players,
            PlayerLevelRepository attempts,
            GameRoundRepository rounds,
            RoundGuessRepository guesses,
            LevelService levels,
            WorldQuestionService world,
            FishApiClient fish,
            ObjectMapper json) {
        this.players = players;
        this.attempts = attempts;
        this.rounds = rounds;
        this.guesses = guesses;
        this.levels = levels;
        this.world = world;
        this.fish = fish;
        this.json = json;
    }

    @Transactional
    public ApiDtos.GameState start(long playerId, int levelNo) {
        Player player = lockedPlayer(playerId);
        PlayerLevel attempt =
                attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, LIVE).orElse(null);
        if (attempt == null) {
            if (levelNo > 1
                    && !attempts.existsByPlayer_IdAndLevelNoAndStatus(
                            playerId, levelNo - 1, AttemptStatus.COMPLETED)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Complete the previous level first");
            }
            attempts.findByPlayer_IdAndStatus(playerId, AttemptStatus.IN_PROGRESS)
                    .ifPresent(
                            other -> {
                                throw new ResponseStatusException(
                                        HttpStatus.CONFLICT, "Another level is in progress");
                            });
            attempt = attempts.save(new PlayerLevel(player, levels.settings(levelNo), levelNo));
        }
        if (attempt.getStatus() == AttemptStatus.COMPLETED) {
            return state(attempt);
        }
        GameRound active =
                rounds.findFirstByPlayerLevel_IdAndStatus(attempt.getId(), RoundStatus.ACTIVE)
                        .orElse(null);
        boolean settledInterruptedRound = false;
        if (active != null) {
            if (active.getGameType() == GameType.FISH_BONUS) {
                finish(active, RoundStatus.ABANDONED, Instant.now());
                GameRules.loseHearts(attempt, 2, Instant.now());
                attempt.setBonusStatus(BonusStatus.DONE);
                settledInterruptedRound = true;
            } else if (!Instant.now().isBefore(active.getDeadlineAt())) {
                finish(active, RoundStatus.TIMED_OUT, active.getDeadlineAt());
                GameRules.loseHearts(attempt, 1, Instant.now());
                settledInterruptedRound = true;
            } else {
                return state(attempt);
            }
        }
        // Commit a timeout/leave penalty before making another external API call.
        if (!settledInterruptedRound
                && attempt.getStatus() == AttemptStatus.IN_PROGRESS
                && attempt.getBonusStatus() != BonusStatus.PENDING) {
            createWorld(attempt);
        }
        return state(attempt);
    }

    @Transactional
    public ApiDtos.AnswerResult answerWorld(long playerId, ApiDtos.WorldAnswer input) {
        PlayerLevel attempt =
                ownedActiveRound(playerId, input.roundId(), GameType.WORLD).getPlayerLevel();
        GameRound round = rounds.findById(input.roundId()).orElseThrow();
        Instant now = Instant.now();
        if (!now.isBefore(round.getDeadlineAt())) {
            finish(round, RoundStatus.TIMED_OUT, round.getDeadlineAt());
            GameRules.loseHearts(attempt, 1, now);
            return new ApiDtos.AnswerResult(false, 1, 0, state(attempt));
        }
        List<String> options = options(round);
        if (!options.contains(input.choice())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid choice");
        }
        boolean correct = input.choice().equals(answer(round, "choice"));
        int lost = 0, gained = 0;
        if (correct) {
            gained = GameRules.points(attempt.getLevel(), round, now);
            attempt.setPoints(attempt.getPoints() + gained);
            attempt.setCorrectCount(attempt.getCorrectCount() + 1);
            finish(round, RoundStatus.COMPLETED, now);
            if (attempt.getCorrectCount() >= attempt.getLevel().getRequiredCorrect()) {
                attempt.setStatus(AttemptStatus.COMPLETED);
                attempt.setCompletedAt(now);
            } else if (attempt.getBonusStatus() == BonusStatus.NONE
                    && attempt.getCorrectCount() >= attempt.getLevel().getBonusAfterCorrect()) {
                attempt.setBonusStatus(
                        attempt.getHeartsRemaining() >= 2 ? BonusStatus.PENDING : BonusStatus.DONE);
            }
        } else {
            lost = 1;
            GameRules.loseHearts(attempt, lost, now);
            if (attempt.getStatus() == AttemptStatus.RESET) {
                finish(round, RoundStatus.ABANDONED, now);
            }
        }
        guesses.save(new RoundGuess(round, input.choice(), correct, lost, gained, now));
        return new ApiDtos.AnswerResult(correct, lost, gained, state(attempt));
    }

    @Transactional
    public ApiDtos.GameState playBonus(long playerId, int levelNo) {
        PlayerLevel attempt = activeAttempt(playerId, levelNo);
        if (attempt.getBonusStatus() != BonusStatus.PENDING || attempt.getHeartsRemaining() < 2) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bonus is not available");
        }
        FishApiClient.FishQuestion question = fish.fetch();
        Level settings = levels.bonusSettings();
        Instant now = Instant.now();
        try {
            GameRound round =
                    new GameRound(
                            attempt,
                            (int) rounds.countByPlayerLevel_Id(attempt.getId()) + 1,
                            GameType.FISH_BONUS,
                            QuestionType.FISH_COUNT,
                            "Count the fish and chests",
                            question.imageUrl(),
                            "{}",
                            json.writeValueAsString(
                                    Map.of("fish", question.fish(), "chest", question.chest())),
                            now,
                            now.plusSeconds(settings.getSecondsPerRound()));
            rounds.save(round);
            attempt.setBonusStatus(BonusStatus.ACTIVE);
            return state(attempt);
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional
    public ApiDtos.GameState skipBonus(long playerId, int levelNo) {
        PlayerLevel attempt = activeAttempt(playerId, levelNo);
        if (attempt.getBonusStatus() != BonusStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No pending bonus");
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
        boolean correct =
                inTime
                        && input.fish().toString().equals(answer(round, "fish"))
                        && input.chest().toString().equals(answer(round, "chest"));
        int lost = correct ? 0 : 2;
        int gained = correct ? GameRules.points(levels.bonusSettings(), round, now) : 0;
        finish(
                round,
                inTime ? RoundStatus.COMPLETED : RoundStatus.TIMED_OUT,
                inTime ? now : round.getDeadlineAt());
        attempt.setBonusStatus(BonusStatus.DONE);
        if (correct) {
            attempt.setBonusPoints(attempt.getBonusPoints() + gained);
        } else {
            GameRules.loseHearts(attempt, lost, now);
        }
        guesses.save(
                new RoundGuess(
                        round, input.fish() + "," + input.chest(), correct, lost, gained, now));
        return new ApiDtos.AnswerResult(correct, lost, gained, state(attempt));
    }

    @Transactional
    public ApiDtos.GameState leaveBonus(long playerId, int levelNo) {
        PlayerLevel attempt = activeAttempt(playerId, levelNo);
        GameRound round =
                rounds.findFirstByPlayerLevel_IdAndStatus(attempt.getId(), RoundStatus.ACTIVE)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.CONFLICT, "No active bonus"));
        if (round.getGameType() != GameType.FISH_BONUS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No active bonus");
        }
        finish(round, RoundStatus.ABANDONED, Instant.now());
        attempt.setBonusStatus(BonusStatus.DONE);
        GameRules.loseHearts(attempt, 2, Instant.now());
        return state(attempt);
    }

    @Transactional
    public ApiDtos.GameState reset(long playerId, int levelNo) {
        Player player = lockedPlayer(playerId);
        PlayerLevel old =
                attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, LIVE)
                        .orElseGet(
                                () ->
                                        attempts.findFirstByPlayer_IdAndLevelNoAndStatusOrderByIdDesc(
                                                        playerId, levelNo, AttemptStatus.RESET)
                                                .orElseThrow(
                                                        () ->
                                                                new ResponseStatusException(
                                                                        HttpStatus.NOT_FOUND,
                                                                        "Level attempt missing")));
        if (old.getStatus() == AttemptStatus.COMPLETED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Completed levels cannot be restarted");
        }
        attempts.findByPlayer_IdAndStatus(playerId, AttemptStatus.IN_PROGRESS)
                .ifPresent(
                        other -> {
                            if (!other.getId().equals(old.getId())) {
                                throw new ResponseStatusException(
                                        HttpStatus.CONFLICT, "Another level is in progress");
                            }
                        });
        rounds.findFirstByPlayerLevel_IdAndStatus(old.getId(), RoundStatus.ACTIVE)
                .ifPresent(round -> finish(round, RoundStatus.ABANDONED, Instant.now()));
        if (old.getStatus() != AttemptStatus.RESET) {
            old.setStatus(AttemptStatus.RESET);
            old.setResetAt(Instant.now());
            attempts.saveAndFlush(old);
        }
        return state(attempts.save(new PlayerLevel(player, levels.settings(levelNo), levelNo)));
    }

    private Player lockedPlayer(long id) {
        return players.findWithLockById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private PlayerLevel activeAttempt(long playerId, int levelNo) {
        lockedPlayer(playerId);
        return attempts.findByPlayer_IdAndLevelNoAndStatusIn(
                        playerId, levelNo, List.of(AttemptStatus.IN_PROGRESS))
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.CONFLICT, "No active level"));
    }

    private GameRound ownedActiveRound(long playerId, long roundId, GameType type) {
        lockedPlayer(playerId);
        GameRound round =
                rounds.findById(roundId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!round.getPlayerLevel().getPlayer().getId().equals(playerId)
                || round.getGameType() != type
                || round.getStatus() != RoundStatus.ACTIVE
                || round.getPlayerLevel().getStatus() != AttemptStatus.IN_PROGRESS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Round is no longer active");
        }
        return round;
    }

    private void createWorld(PlayerLevel attempt) {
        int roundNo = (int) rounds.countByPlayerLevel_Id(attempt.getId()) + 1;
        PreparedQuestion question = world.prepare(attempt.getLevelNo(), roundNo);
        Instant now = Instant.now();
        try {
            rounds.save(
                    new GameRound(
                            attempt,
                            roundNo,
                            question.gameType(),
                            question.questionType(),
                            question.prompt(),
                            question.imageUrl(),
                            json.writeValueAsString(question.options()),
                            question.answerJson(),
                            now,
                            now.plusSeconds(attempt.getLevel().getSecondsPerRound())));
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
    }

    private void finish(GameRound round, RoundStatus status, Instant when) {
        if (round.getStatus() != RoundStatus.ACTIVE) {
            return;
        }
        round.setStatus(status);
        round.setFinishedAt(when);
        long elapsed = Math.max(0, Duration.between(round.getShownAt(), when).toSeconds());
        PlayerLevel attempt = round.getPlayerLevel();
        attempt.setTotalTimeSec(
                attempt.getTotalTimeSec()
                        + (int) Math.min(elapsed, Integer.MAX_VALUE - attempt.getTotalTimeSec()));
    }

    private String answer(GameRound round, String key) {
        try {
            return json.readTree(round.getAnswerData()).path(key).asText();
        } catch (JacksonException e) {
            throw new IllegalStateException("Saved answer is invalid", e);
        }
    }

    private List<String> options(GameRound round) {
        try {
            return json.readerForListOf(String.class).readValue(round.getQuestionData());
        } catch (JacksonException e) {
            throw new IllegalStateException("Saved question is invalid", e);
        }
    }

    private ApiDtos.GameState state(PlayerLevel attempt) {
        GameRound active =
                rounds.findFirstByPlayerLevel_IdAndStatus(attempt.getId(), RoundStatus.ACTIVE)
                        .orElse(null);
        ApiDtos.Question question =
                active == null
                        ? null
                        : new ApiDtos.Question(
                                active.getId(),
                                active.getGameType(),
                                active.getQuestionType(),
                                active.getPrompt(),
                                active.getImageUrl(),
                                active.getGameType() == GameType.WORLD
                                        ? options(active)
                                        : List.of(),
                                active.getShownAt(),
                                active.getDeadlineAt());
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
}
