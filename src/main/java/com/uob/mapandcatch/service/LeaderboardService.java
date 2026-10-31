package com.uob.mapandcatch.service;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.enums.AttemptStatus;
import com.uob.mapandcatch.repository.PlayerLevelRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class LeaderboardService {
    private static final List<AttemptStatus> COUNTED = List.of(AttemptStatus.IN_PROGRESS, AttemptStatus.COMPLETED);

    private final PlayerLevelRepository attempts;

    @Transactional(readOnly = true)
    public List<ApiDtos.LeaderboardEntry> list(Integer levelNo) {
        if (levelNo == null) {
            return attempts.overallLeaderboard(COUNTED);
        }

        return attempts.levelLeaderboard(COUNTED, levelNo);
    }
}
