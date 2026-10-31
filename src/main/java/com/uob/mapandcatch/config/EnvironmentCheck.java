package com.uob.mapandcatch.config;

import jakarta.annotation.PostConstruct;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

/** Stops the server at startup when a setting needed by the chosen environment is empty. */
@Component
@RequiredArgsConstructor
public class EnvironmentCheck {
    private final CountryApiProperties countries;

    @PostConstruct
    void check() {
        if (countries.mode() == CountryApiProperties.Mode.PRODUCTION && isBlank(countries.apiKey())) {
            throw new IllegalStateException("COUNTRIES_API_KEY must be set in .env when ENVIRONMENT=production");
        }

        if (countries.mode() == CountryApiProperties.Mode.LOCAL && isBlank(countries.placeholderImageUrl())) {
            throw new IllegalStateException("LOCAL_IMAGE_URL must be set in .env when ENVIRONMENT=local");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
