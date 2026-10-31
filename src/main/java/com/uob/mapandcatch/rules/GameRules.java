package com.uob.mapandcatch.rules;

import com.uob.mapandcatch.entity.GameRound;
import com.uob.mapandcatch.entity.Level;
import com.uob.mapandcatch.entity.PlayerLevel;
import com.uob.mapandcatch.enums.AttemptStatus;

import java.time.Duration;
import java.time.Instant;

public final class GameRules {
    public static final Duration PREPARED_WINDOW = Duration.ofMinutes(5);

    private GameRules() {}

    public static int points(Level settings, GameRound round, Instant answeredAt) {
        double used = Duration.between(round.getShownAt(), answeredAt).toMillis() / 1000.0;
        double remaining = Math.max(0, 1 - used / settings.getSecondsPerRound());
        return (int) Math.round(settings.getBasePoints() + settings.getTimeBonusPoints() * remaining);
    }

    public static void loseHearts(PlayerLevel attempt, int hearts, Instant at) {
        if (hearts < 1) {
            throw new IllegalArgumentException("Heart loss must be positive");
        }

        attempt.setMistakes(attempt.getMistakes() + 1);
        attempt.setHeartsRemaining(Math.max(0, attempt.getHeartsRemaining() - hearts));

        if (attempt.getHeartsRemaining() == 0) {
            attempt.setStatus(AttemptStatus.RESET);
            attempt.setResetAt(at);
        }
    }
}
