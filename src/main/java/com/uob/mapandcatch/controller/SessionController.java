package com.uob.mapandcatch.controller;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.security.CurrentPlayer;
import com.uob.mapandcatch.service.SessionService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** The places a player is signed in, and signing them out. */
@RestController
@RequestMapping("/me/sessions")
@RequiredArgsConstructor
public class SessionController {
    private final SessionService sessions;
    private final CurrentPlayer currentPlayer;

    @GetMapping
    public ApiDtos.SessionList list() {
        return sessions.list(currentPlayer.id(), currentPlayer.sessionId());
    }

    // The body with the password is needed to sign out an older session, see SessionService.
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> signOut(
            @PathVariable String id, @Valid @RequestBody(required = false) ApiDtos.SessionPassword input) {
        sessions.revoke(currentPlayer.id(), currentPlayer.sessionId(), id, input == null ? null : input.password());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> signOutOthers(@Valid @RequestBody(required = false) ApiDtos.SessionPassword input) {
        sessions.revokeOthers(currentPlayer.id(), currentPlayer.sessionId(), input == null ? null : input.password());
        return ResponseEntity.noContent().build();
    }
}
