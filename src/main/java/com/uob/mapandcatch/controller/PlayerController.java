package com.uob.mapandcatch.controller;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.security.CurrentPlayer;
import com.uob.mapandcatch.service.AuthService;
import com.uob.mapandcatch.service.LoginHistoryService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/me")
@RequiredArgsConstructor
public class PlayerController {
    private final AuthService auth;
    private final CurrentPlayer currentPlayer;
    private final LoginHistoryService logins;

    @GetMapping
    public ApiDtos.Profile get() {
        return auth.profile(auth.player(currentPlayer.id()));
    }

    // The latest sign ins, newest first, with where they came from.
    @GetMapping("/logins")
    public List<ApiDtos.SignIn> logins() {
        return logins.latest(currentPlayer.id());
    }

    @PutMapping
    public ApiDtos.Profile update(@Valid @RequestBody ApiDtos.ProfileUpdate input) {
        return auth.updateProfile(auth.player(currentPlayer.id()), input);
    }

    @PutMapping("/password")
    public ResponseEntity<Void> password(@Valid @RequestBody ApiDtos.PasswordUpdate input) {
        auth.changePassword(auth.player(currentPlayer.id()), currentPlayer.sessionId(), input);
        return ResponseEntity.noContent().build();
    }
}
