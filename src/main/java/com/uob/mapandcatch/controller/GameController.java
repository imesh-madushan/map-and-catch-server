package com.uob.mapandcatch.controller;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.security.CurrentPlayer;
import com.uob.mapandcatch.service.GameService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/game")
@RequiredArgsConstructor
public class GameController {
    private final GameService game;
    private final CurrentPlayer currentPlayer;

    @PostMapping("/answer")
    public ApiDtos.AnswerResult answer(@Valid @RequestBody ApiDtos.WorldAnswer input) {
        return game.answerWorld(currentPlayer.id(), input);
    }

    @PostMapping("/rounds/{roundId}/ready")
    public ApiDtos.GameState ready(@PathVariable long roundId) {
        return game.ready(currentPlayer.id(), roundId);
    }

    @PostMapping("/bonus/{levelNo}/play")
    public ApiDtos.GameState playBonus(@PathVariable int levelNo) {
        return game.playBonus(currentPlayer.id(), levelNo);
    }

    @PostMapping("/bonus/{levelNo}/skip")
    public ApiDtos.GameState skipBonus(@PathVariable int levelNo) {
        return game.skipBonus(currentPlayer.id(), levelNo);
    }

    @PostMapping("/bonus/{levelNo}/leave")
    public ApiDtos.GameState leaveBonus(@PathVariable int levelNo) {
        return game.leaveBonus(currentPlayer.id(), levelNo);
    }

    @PostMapping("/bonus/answer")
    public ApiDtos.AnswerResult answerBonus(@Valid @RequestBody ApiDtos.FishAnswer input) {
        return game.answerFish(currentPlayer.id(), input);
    }
}
