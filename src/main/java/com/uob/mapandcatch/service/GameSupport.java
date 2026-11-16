package com.uob.mapandcatch.service;

import com.uob.mapandcatch.config.EnvironmentProperties;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.*;
import com.uob.mapandcatch.enums.*;
import com.uob.mapandcatch.repository.*;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;

/** Lookups and response mapping shared by GameService and BonusService. */
@Component
@RequiredArgsConstructor
class GameSupport {
    private final PlayerRepository players;
    private final PlayerLevelRepository attempts;
    private final GameRoundRepository rounds;
    private final RoundGuessRepository guesses;
    private final ObjectMapper json;
    private final EnvironmentProperties environment;

    /** Result of the first short transaction of start and play: either finished, or the API must be called. */
    record Plan(ApiDtos.GameState done, int roundNo) {}

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    // Get the player from id with locking the player row in database to prevent concurrent access.
    Player lockedPlayer(long id) {
        return players.findWithLockById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    PlayerLevel activeAttempt(long playerId, int levelNo) {
        lockedPlayer(playerId);
        return attempts.findByPlayer_IdAndLevelNoAndStatusIn(playerId, levelNo, List.of(AttemptStatus.IN_PROGRESS))
                .orElseThrow(() -> conflict("No active level"));
    }

    // Get the round owned by the player, if not that round is not owned by the player, throw 409 error.
    GameRound ownedRound(long playerId, long roundId) {
        lockedPlayer(playerId);
        GameRound round = rounds.findById(roundId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        if (!round.getPlayerLevel().getPlayer().getId().equals(playerId)) {
            throw conflict("Round is no longer active");
        }

        return round;
    }

    // Check whether the round is active.
    void requireActive(GameRound round, GameType type) {
        if (round.getGameType() != type
                || round.getStatus() != RoundStatus.ACTIVE
                || round.getPlayerLevel().getStatus() != AttemptStatus.IN_PROGRESS) {
            throw conflict("Round is no longer active");
        }
    }

    // Check if the player has already answered this round with the same requestId, and return the previous result if so.
    Optional<ApiDtos.AnswerResult> repeatedAnswer(GameRound round, String requestId) {
        return guesses.findByRound_IdAndRequestId(round.getId(), requestId)
                .map(guess -> new ApiDtos.AnswerResult(
                        guess.isCorrect(), guess.getHeartsLost(), guess.getPointsEarned(), state(round.getPlayerLevel())));
    }

    // Get the round that is currently active for the player.
    Optional<GameRound> activeRound(PlayerLevel attempt) {
        return rounds.findFirstByPlayerLevel_IdAndStatus(attempt.getId(), RoundStatus.ACTIVE);
    }

    // Get the round that is prepared for the player.
    Optional<GameRound> preparedRound(PlayerLevel attempt) {
        return rounds.findFirstByPlayerLevel_IdAndStatus(attempt.getId(), RoundStatus.PREPARED);
    }

    int nextRoundNo(PlayerLevel attempt) {
        return (int) rounds.countByPlayerLevel_Id(attempt.getId()) + 1;
    }

    // The answer for the round
    String answer(GameRound round, String key) {
        return json.readTree(round.getAnswerData()).path(key).asText();
    }

    // The question answer options, if any, for the round. Only used for World rounds.
    List<String> options(GameRound round) {
        return json.readerForListOf(String.class).readValue(round.getQuestionData());
    }

    // Map the player attempt to the API response.
    ApiDtos.GameState state(PlayerLevel attempt) {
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
                round.getDeadlineAt(),
                environment.isLocal() ? localAnswer(round) : null);
    }

    // What a developer needs to answer the question, or nothing outside the local environment.
    private String localAnswer(GameRound round) {
        if (round.getGameType() == GameType.WORLD) {
            return answer(round, "choice");
        }

        return answer(round, "fish") + " fish, " + answer(round, "chest") + " chest";
    }
}
