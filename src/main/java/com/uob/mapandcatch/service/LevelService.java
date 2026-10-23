package com.uob.mapandcatch.service;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.Level;
import com.uob.mapandcatch.entity.PlayerLevel;
import com.uob.mapandcatch.enums.AttemptStatus;
import com.uob.mapandcatch.enums.LevelType;
import com.uob.mapandcatch.repository.LevelRepository;
import com.uob.mapandcatch.repository.PlayerLevelRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class LevelService {

    private final LevelRepository levels;

    private final PlayerLevelRepository attempts;

    public LevelService(LevelRepository levels, PlayerLevelRepository attempts) {
        this.levels = levels;
        this.attempts = attempts;
    }

    public Level settings(int number) {
        if (number < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid level number");
        }
        return number < 5
                ? levels.findByLevelNoAndType(number, LevelType.NORMAL)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Level settings missing"))
                : levels.findFirstByTypeAndLevelNoLessThanEqualOrderByLevelNoDesc(
                                LevelType.ENDLESS, number)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Endless level settings missing"));
    }

    public Level bonusSettings() {
        return levels.findByTypeAndLevelNoIsNull(LevelType.BONUS)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Bonus settings missing"));
    }

    public List<ApiDtos.LevelView> list(long playerId) {
        Map<Integer, PlayerLevel> live =
                attempts.findByPlayer_IdOrderByLevelNoAsc(playerId).stream()
                        .filter(a -> a.getStatus() != AttemptStatus.RESET)
                        .collect(
                                Collectors.toMap(
                                        PlayerLevel::getLevelNo, Function.identity(), (a, b) -> a));
        int highest = live.keySet().stream().mapToInt(Integer::intValue).max().orElse(0);
        List<ApiDtos.LevelView> result = new ArrayList<>();
        for (int number = 1; number <= Math.max(5, highest + 1); number++) {
            Level settings = settings(number);
            String state =
                    live.containsKey(number)
                            ? live.get(number).getStatus().name()
                            : number == 1
                                            || (live.containsKey(number - 1)
                                                    && live.get(number - 1).getStatus()
                                                            == AttemptStatus.COMPLETED)
                                    ? "UNLOCKED"
                                    : "LOCKED";
            result.add(
                    new ApiDtos.LevelView(
                            number,
                            state,
                            settings.getRequiredCorrect(),
                            settings.getSecondsPerRound(),
                            settings.getStartingHearts(),
                            settings.getBasePoints(),
                            settings.getTimeBonusPoints()));
        }
        return result;
    }
}
