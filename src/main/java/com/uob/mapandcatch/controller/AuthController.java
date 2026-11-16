package com.uob.mapandcatch.controller;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.event.LoginSucceeded;
import com.uob.mapandcatch.security.ClientAddress;
import com.uob.mapandcatch.security.SessionCookie;
import com.uob.mapandcatch.service.AuthService;
import com.uob.mapandcatch.service.JwtService;
import com.uob.mapandcatch.service.SessionService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

/** Signing in and out. The token is sent as an httpOnly cookie and is never part of a response body. */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {
    private static final String BEARER = "Bearer ";

    private final AuthService auth;
    private final ApplicationEventPublisher events;
    private final ClientAddress clientAddress;
    private final JwtDecoder decoder;
    private final JwtService tokens;
    private final SessionCookie cookie;
    private final SessionService sessions;

    @PostMapping("/register")
    public ResponseEntity<ApiDtos.Identity> register(@Valid @RequestBody ApiDtos.Register input, HttpServletRequest request) {
        ApiDtos.Token token = auth.register(input, origin(request));
        return signedIn(token);
    }

    @PostMapping("/login")
    public ResponseEntity<ApiDtos.Identity> login(@Valid @RequestBody ApiDtos.Login input, HttpServletRequest request) {
        ApiDtos.Token token = auth.login(input, origin(request));
        String sessionId = decoder.decode(token.token()).getId();
        events.publishEvent(new LoginSucceeded(token.playerId(), sessionId, clientAddress.of(request), request.getHeader("User-Agent"), Instant.now()));
        return signedIn(token);
    }

    /**
     * Ends this session on the server and makes the browser forget the cookie. It always answers 204, even when the
     * cookie is missing or already expired, so a stale cookie can always be cleared.
     */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        // Like every other call, the header wins over the cookie.
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        String token = header != null && header.startsWith(BEARER) ? header.substring(BEARER.length()) : cookie.read(request);

        if (token != null) {
            try {
                Jwt jwt = decoder.decode(token);
                sessions.revoke(Long.parseLong(jwt.getSubject()), jwt.getId(), jwt.getId(), null);
            }
            catch (JwtException | NumberFormatException error) {
                // Nothing to end, the session was already gone.
            }
        }

        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.clear().toString()).build();
    }

    /**
     * Sets the cookie and returns the identity at login or register
     */
    private ResponseEntity<ApiDtos.Identity> signedIn(ApiDtos.Token token) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.issue(token.token(), tokens.lifetime()).toString())
                .body(ApiDtos.Identity.of(token));
    }

    private AuthService.Origin origin(HttpServletRequest request) {
        return new AuthService.Origin(clientAddress.of(request), request.getHeader("User-Agent"));
    }
}
