package com.uob.mapandcatch.controller;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.security.CurrentPlayer;
import com.uob.mapandcatch.service.GameService;
import com.uob.mapandcatch.service.LevelService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/levels")
@RequiredArgsConstructor
public class LevelController {
    private final LevelService levels;
    private final GameService game;
    private final CurrentPlayer currentPlayer;

    @GetMapping
    public List<ApiDtos.LevelView> list() {
        return levels.list(currentPlayer.id());
    }

    @PostMapping("/{number}/start")
    public ApiDtos.GameState start(@PathVariable int number) {
        return game.start(currentPlayer.id(), number);
    }

    // The body must confirm that the points of the finished level are cleared.
    @PostMapping("/{number}/replay")
    public ApiDtos.GameState replay(@PathVariable int number, @Valid @RequestBody ApiDtos.Replay input) {
        return game.replay(currentPlayer.id(), number);
    }

    @PostMapping("/{number}/reset")
    public ApiDtos.GameState reset(@PathVariable int number) {
        return game.reset(currentPlayer.id(), number);
    }
}
