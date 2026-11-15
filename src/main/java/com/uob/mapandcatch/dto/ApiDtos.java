package com.uob.mapandcatch.dto;

import com.uob.mapandcatch.enums.*;

import com.fasterxml.jackson.annotation.JsonInclude;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;

public final class ApiDtos {
    private ApiDtos() {}

    public record Register(@NotBlank @Size(max = 30) String username, @NotBlank @Size(max = 50) String displayName, @NotBlank @Size(min = 8, max = 72) String password) {}

    public record Login(@NotBlank String username, @NotBlank @Size(max = 72) String password) {}

    // What the service hands to the controller. The token only travels in the cookie, never in a response body.
    public record Token(String token, long playerId, String username, String displayName) {}

    // The body of a login or register answer.
    public record Identity(long playerId, String username, String displayName) {
        public static Identity of(Token token) {
            return new Identity(token.playerId(), token.username(), token.displayName());
        }
    }

    public record Profile(long id, String username, String displayName, Instant createdAt) {}

    public record ProfileUpdate(@NotBlank @Size(max = 50) String displayName) {}

    public record PasswordUpdate(@NotBlank @Size(max = 72) String currentPassword, @NotBlank @Size(min = 8, max = 72) String newPassword) {}

    public record LevelView(
            int levelNo,
            String state,
            int requiredCorrect,
            int secondsPerRound,
            int startingHearts,
            int basePoints,
            int timeBonusPoints,
            int heartsRemaining,
            int correctCount,
            int mistakes,
            int points,
            int totalTimeSec) {}

    public record Question(
            long id,
            GameType gameType,
            QuestionType questionType,
            RoundStatus status,
            String prompt,
            String imageUrl,
            List<String> options,
            Instant shownAt,
            Instant deadlineAt,
            // Only sent when the server runs with ENVIRONMENT=local, so developers can test without guessing.
            @JsonInclude(JsonInclude.Include.NON_NULL) String answer) {}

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

    public record WorldAnswer(@NotNull Long roundId, @NotBlank String choice, @NotBlank @Size(max = 64) String requestId) {}

    // confirmClear: the player was told that the points of the finished level are cleared.
    public record Replay(@AssertTrue boolean confirmClear) {}

    public record FishAnswer(@NotNull Long roundId, @NotNull @Min(0) Integer fish, @NotNull @Min(0) Integer chest, @NotBlank @Size(max = 64) String requestId) {}

    public record AnswerResult(boolean correct, int heartsLost, int pointsEarned, GameState state) {}

    public record SignIn(
            String ip, String location, String countryCode, Double latitude, Double longitude, String device, Instant at) {
        public static SignIn of(String ip, com.uob.mapandcatch.client.geo.Location where, String device, Instant at) {
            return new SignIn(ip, where.label(), where.countryCode(), where.latitude(), where.longitude(), device, at);
        }
    }

    public record SessionView(
            String id, boolean current, String device, String location, String ip, Instant startedAt, Instant lastSeenAt) {}

    // olderAllowedAt: from then on this session may sign out older ones, with the password.
    public record SessionList(List<SessionView> sessions, Instant olderAllowedAt) {}

    public record SessionPassword(@Size(max = 72) String password) {}

    public record Health(String status) {}

    public record LeaderboardEntry(int rank, long playerId, String displayName, long points, long totalTimeSec, long mistakes, int levelNo) {
        public LeaderboardEntry withRank(int newRank) {
            return new LeaderboardEntry(newRank, playerId, displayName, points, totalTimeSec, mistakes, levelNo);
        }
    }
}
