package com.uob.mapandcatch.controller;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.service.LeaderboardService;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class LeaderboardController {
    private final LeaderboardService leaderboard;

    // The levels that have a ranking, the highest first.
    @GetMapping("/leaderboard/levels")
    public List<Integer> levels() {
        return leaderboard.levelsWithScores();
    }

    @GetMapping("/leaderboard")
    public List<ApiDtos.LeaderboardEntry> list(@RequestParam(required = false) Integer level) {
        return leaderboard.list(level);
    }
}
