package com.uob.mapandcatch.service;

import com.uob.mapandcatch.client.geo.GeoLocator;
import com.uob.mapandcatch.client.geo.Location;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.event.LoginSucceeded;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/** Warns the player's other open sessions straight away that someone signed in to the account. */
@Slf4j
@Component
@RequiredArgsConstructor
public class LoginNoticeListener {
    private final GeoLocator geo;
    private final NotificationHub hub;

    @Async
    @EventListener
    public void on(LoginSucceeded event) {
        try {
            Location location = geo.locate(event.ip());
            ApiDtos.SignIn notice =
                    ApiDtos.SignIn.of(event.ip(), location, DeviceLabel.of(event.userAgent()), event.at());
            hub.sendExcept(event.playerId(), event.sessionId(), "login", notice);
        }
        catch (RuntimeException error) {
            log.warn("Could not warn the sessions of player {}: {}", event.playerId(), error.getMessage());
        }
    }
}
