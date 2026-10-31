package com.uob.mapandcatch.dto;

import com.uob.mapandcatch.enums.*;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;

public final class ApiDtos {

    private ApiDtos() {}

    public record Register(
            @NotBlank @Size(max = 30) String username,
            @NotBlank @Size(max = 50) String displayName,
            @NotBlank @Size(min = 8) String password) {}

    public record Login(@NotBlank String username, @NotBlank String password) {}

    public record Token(String token, long playerId, String username, String displayName) {}

    public record Profile(long id, String username, String displayName, Instant createdAt) {}

    public record ProfileUpdate(@NotBlank @Size(max = 50) String displayName) {}

    public record PasswordUpdate(
            @NotBlank String currentPassword, @NotBlank @Size(min = 8) String newPassword) {}

    public record LevelView(
            int levelNo,
            String state,
            int requiredCorrect,
            int secondsPerRound,
            int startingHearts,
            int basePoints,
            int timeBonusPoints) {}

    public record Question(
            long id,
            GameType gameType,
            QuestionType questionType,
            String prompt,
            String imageUrl,
            List<String> options,
            Instant shownAt,
            Instant deadlineAt) {}

    public record GameState(
            long attemptId,
            int levelNo,
            AttemptStatus status,
            int heartsRemaining,
            int correctCount,
            int requiredCorrect,
            int mistakes,
            int points,
            int bonusPoints,
            int totalTimeSec,
            BonusStatus bonusStatus,
            Instant completedAt,
            Question question) {}

    public record WorldAnswer(@NotNull Long roundId, @NotBlank String choice) {}

    public record FishAnswer(
            @NotNull Long roundId, @NotNull @Min(0) Integer fish, @NotNull @Min(0) Integer chest) {}

    public record AnswerResult(
            boolean correct, int heartsLost, int pointsEarned, GameState state) {}

    public record LeaderboardEntry(long playerId, String displayName, long points, int levelNo) {}
}
