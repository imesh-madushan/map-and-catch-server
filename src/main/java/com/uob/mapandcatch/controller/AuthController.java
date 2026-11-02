package com.uob.mapandcatch.controller;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.event.LoginSucceeded;
import com.uob.mapandcatch.security.ClientAddress;
import com.uob.mapandcatch.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService auth;
    private final ApplicationEventPublisher events;
    private final ClientAddress clientAddress;
    private final JwtDecoder decoder;

    @PostMapping("/register")
    public ApiDtos.Token register(@Valid @RequestBody ApiDtos.Register input, HttpServletRequest request) {
        return auth.register(input, origin(request));
    }

    @PostMapping("/login")
    public ApiDtos.Token login(@Valid @RequestBody ApiDtos.Login input, HttpServletRequest request) {
        ApiDtos.Token token = auth.login(input, origin(request));
        String sessionId = decoder.decode(token.token()).getId();
        events.publishEvent(new LoginSucceeded(
                token.playerId(), sessionId, clientAddress.of(request), request.getHeader("User-Agent"), Instant.now()));
        return token;
    }

    private AuthService.Origin origin(HttpServletRequest request) {
        return new AuthService.Origin(clientAddress.of(request), request.getHeader("User-Agent"));
    }
}
