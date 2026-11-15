package com.uob.mapandcatch.service;

import com.uob.mapandcatch.client.geo.GeoLocator;
import com.uob.mapandcatch.client.geo.Location;
import com.uob.mapandcatch.event.LoginSucceeded;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/** Saves where each sign in came from, in the history and on its session. It runs in the background, so a slow location lookup never delays a sign in. */
@Slf4j
@Component
@RequiredArgsConstructor
public class LoginHistoryListener {
    private final GeoLocator geo;
    private final LoginHistoryService history;
    private final SessionService sessions;

    @Async
    @EventListener
    public void on(LoginSucceeded event) {
        try {
            Location location = geo.locate(event.ip());
            sessions.setLocation(event.sessionId(), location.label());
            history.record(event.playerId(), event.ip(), location, DeviceLabel.of(event.userAgent()), event.at());
        }
        catch (RuntimeException error) {
            log.warn("Could not save the sign in of player {}: {}", event.playerId(), error.getMessage());
        }
    }
}
