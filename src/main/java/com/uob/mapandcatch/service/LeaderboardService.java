package com.uob.mapandcatch.service;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.PlayerLevel;
import com.uob.mapandcatch.enums.AttemptStatus;
import com.uob.mapandcatch.repository.PlayerLevelRepository;

import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class LeaderboardService {

    private final PlayerLevelRepository attempts;

    public LeaderboardService(PlayerLevelRepository attempts) {
        this.attempts = attempts;
    }

    public List<ApiDtos.LeaderboardEntry> list(Integer levelNo) {
        List<AttemptStatus> included = List.of(AttemptStatus.IN_PROGRESS, AttemptStatus.COMPLETED);
        List<PlayerLevel> rows =
                levelNo == null
                        ? attempts.findByStatusIn(included)
                        : attempts.findByStatusInAndLevelNo(included, levelNo);
        Map<Long, ApiDtos.LeaderboardEntry> totals = new HashMap<>();
        for (PlayerLevel row : rows) {
            long id = row.getPlayer().getId();
            int score = row.getPoints() + row.getBonusPoints();
            ApiDtos.LeaderboardEntry previous = totals.get(id);
            totals.put(
                    id,
                    new ApiDtos.LeaderboardEntry(
                            id,
                            row.getPlayer().getDisplayName(),
                            score + (previous == null ? 0 : previous.points()),
                            levelNo == null ? 0 : levelNo));
        }
        return totals.values().stream()
                .sorted(
                        Comparator.comparingInt(ApiDtos.LeaderboardEntry::points)
                                .reversed()
                                .thenComparing(ApiDtos.LeaderboardEntry::displayName))
                .toList();
    }
}
