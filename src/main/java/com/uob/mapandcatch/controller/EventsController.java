package com.uob.mapandcatch.controller;

import com.uob.mapandcatch.service.NotificationHub;

import lombok.RequiredArgsConstructor;

import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** The live stream of the signed in player, for example "someone signed in to your account". */
@RestController
@RequestMapping("/me")
@RequiredArgsConstructor
public class EventsController {
    private final NotificationHub hub;

    /**
     * Server Sent Events
     * Keeps the connection open and sends messages to the client when events occur.
     * The connection ends when the token expires or the password is changed.
     */
    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@AuthenticationPrincipal Jwt jwt) {
        Number version = jwt.getClaim("ver");
        return hub.subscribe(Long.parseLong(jwt.getSubject()), jwt.getId(), version == null ? 0 : version.intValue(), jwt.getExpiresAt());
    }
}
