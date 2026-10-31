package com.uob.mapandcatch.config;

import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** The ENVIRONMENT setting: local for development, production for real players. */
@Validated
@ConfigurationProperties("mapandcatch")
public record EnvironmentProperties(@NotNull Mode environment) {
    public enum Mode {
        LOCAL,
        PRODUCTION
    }

    public boolean isLocal() {
        return environment == Mode.LOCAL;
    }
}
