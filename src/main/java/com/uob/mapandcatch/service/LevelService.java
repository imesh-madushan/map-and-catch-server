package com.uob.mapandcatch.service;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.Level;
import com.uob.mapandcatch.entity.PlayerLevel;
import com.uob.mapandcatch.enums.AttemptStatus;
import com.uob.mapandcatch.enums.LevelType;
import com.uob.mapandcatch.repository.LevelRepository;
import com.uob.mapandcatch.repository.PlayerLevelRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class LevelService {
    private static final int FIRST_ENDLESS_LEVEL = 5;
    private static final int MIN_LISTED_LEVELS = 5;

    private final LevelRepository levels;
    private final PlayerLevelRepository attempts;

    /**
     * Get the rules for the given level number.
     * (like the number of correct answers required, the challenge time limit, etc.)
     */
    public Level settings(int number) {
        if (number < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid level number");
        }

        if (number < FIRST_ENDLESS_LEVEL) {
            return levels.findByLevelNoAndType(number, LevelType.NORMAL)
                    .orElseThrow(() -> notFound("Level settings missing"));
        }

        return levels.findFirstByTypeAndLevelNoLessThanEqualOrderByLevelNoDesc(LevelType.ENDLESS, number)
                .orElseThrow(() -> notFound("Endless level settings missing"));
    }

    /**
     * Get the rules for the bonus level.
     */
    public Level bonusSettings() {
        return levels.findByTypeAndLevelNoIsNull(LevelType.BONUS)
                .orElseThrow(() -> notFound("Bonus settings missing"));
    }

    public List<ApiDtos.LevelView> list(long playerId) {
        Map<Integer, PlayerLevel> live = attempts.findByPlayer_IdOrderByLevelNoAsc(playerId).stream()
                .filter(attempt -> attempt.getStatus() != AttemptStatus.RESET)
                .collect(Collectors.toMap(PlayerLevel::getLevelNo, Function.identity(), (first, second) -> first));
        int highest = live.keySet().stream().mapToInt(Integer::intValue).max().orElse(0);
        List<ApiDtos.LevelView> result = new ArrayList<>();

        for (int number = 1; number <= Math.max(MIN_LISTED_LEVELS, highest + 1); number++) {
            Level settings = settings(number);
            PlayerLevel attempt = live.get(number);
            result.add(new ApiDtos.LevelView(
                    number,
                    stateOf(number, live),
                    settings.getRequiredCorrect(),
                    settings.getSecondsPerRound(),
                    settings.getStartingHearts(),
                    settings.getBasePoints(),
                    settings.getTimeBonusPoints(),
                    attempt == null ? settings.getStartingHearts() : attempt.getHeartsRemaining(),
                    attempt == null ? 0 : attempt.getCorrectCount(),
                    attempt == null ? 0 : attempt.getMistakes(),
                    attempt == null ? 0 : attempt.getPoints(),
                    attempt == null ? 0 : attempt.getTotalTimeSec()));
        }

        return result;
    }

    private String stateOf(int number, Map<Integer, PlayerLevel> live) {
        if (live.containsKey(number)) {
            return live.get(number).getStatus().name();
        }

        PlayerLevel previous = live.get(number - 1);
        boolean unlocked = number == 1
                || (previous != null && previous.getStatus() == AttemptStatus.COMPLETED);
        return unlocked ? "UNLOCKED" : "LOCKED";
    }

    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
