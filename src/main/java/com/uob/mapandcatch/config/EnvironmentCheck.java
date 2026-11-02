package com.uob.mapandcatch.config;

import jakarta.annotation.PostConstruct;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Set;

/** Stops the server at startup when a setting is empty or does not fit the chosen environment. */
@Component
@RequiredArgsConstructor
public class EnvironmentCheck {
    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");

    private final EnvironmentProperties environment;
    private final CountryApiProperties countries;
    private final CorsProperties cors;
    private final CookieProperties cookie;

    @PostConstruct
    void check() {
        if (countries.apiKey() == null || countries.apiKey().isBlank()) {
            throw new IllegalStateException("COUNTRIES_API_KEY must be set in .env");
        }

        // Browsers drop a SameSite=None cookie unless it is also Secure.
        if ("None".equals(cookie.sameSite()) && !cookie.secure()) {
            throw new IllegalStateException("COOKIE_SAME_SITE=None needs COOKIE_SECURE=true");
        }

        if (!environment.isLocal()) {
            return;
        }

        // Local mode sends the correct answers to the browser, so only the developer's own machine may call it.
        for (String origin : cors.allowedOrigins()) {
            String host = URI.create(origin.trim()).getHost();

            if (host == null || !LOCAL_HOSTS.contains(host)) {
                throw new IllegalStateException(
                        "ENVIRONMENT=local sends the correct answers to the browser, so CORS_ALLOWED_ORIGINS may only "
                                + "list localhost addresses, not " + origin);
            }
        }
    }
}
