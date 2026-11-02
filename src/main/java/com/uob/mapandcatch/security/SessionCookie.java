package com.uob.mapandcatch.security;

import com.uob.mapandcatch.config.CookieProperties;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * The cookie that carries the login token. It is httpOnly, so scripts on the page cannot read it, and the browser
 * sends it by itself. The token inside is the same JWT that the Authorization header accepts.
 */
@Component
@RequiredArgsConstructor
public class SessionCookie {
    public static final String NAME = "mc_session";

    private final CookieProperties properties;

    public ResponseCookie issue(String token, Duration lifetime) {
        return base(token).maxAge(lifetime).build();
    }

    /** A cookie that makes the browser forget the login. */
    public ResponseCookie clear() {
        return base("").maxAge(Duration.ZERO).build();
    }

    /** The token in the cookie of the request, or null. */
    public String read(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }

        for (Cookie cookie : request.getCookies()) {
            if (NAME.equals(cookie.getName()) && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }

        return null;
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(properties.secure())
                .sameSite(properties.sameSite())
                .path("/");
    }
}
