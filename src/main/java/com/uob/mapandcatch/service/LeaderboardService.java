package com.uob.mapandcatch.service;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.enums.AttemptStatus;
import com.uob.mapandcatch.repository.PlayerLevelRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LeaderboardService {
    private static final List<AttemptStatus> COUNTED = List.of(AttemptStatus.IN_PROGRESS, AttemptStatus.COMPLETED);

    private final PlayerLevelRepository attempts;

    @Transactional(readOnly = true)
    public List<ApiDtos.LeaderboardEntry> list(Integer levelNo) {
        List<ApiDtos.LeaderboardEntry> rows = levelNo == null
                ? attempts.overallLeaderboard(COUNTED)
                : attempts.levelLeaderboard(COUNTED, levelNo);
        List<ApiDtos.LeaderboardEntry> ranked = new ArrayList<>();

        // More points first, then less time, then fewer mistakes. Players equal on all three share a rank.
        for (int i = 0; i < rows.size(); i++) {
            ApiDtos.LeaderboardEntry row = rows.get(i);
            boolean tied = i > 0 && sameScore(rows.get(i - 1), row);
            ranked.add(row.withRank(tied ? ranked.get(i - 1).rank() : i + 1));
        }

        return ranked;
    }

    private boolean sameScore(ApiDtos.LeaderboardEntry first, ApiDtos.LeaderboardEntry second) {
        return first.points() == second.points()
                && first.totalTimeSec() == second.totalTimeSec()
                && first.mistakes() == second.mistakes();
    }
}
