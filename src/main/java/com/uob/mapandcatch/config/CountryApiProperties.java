package com.uob.mapandcatch.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("mapandcatch.countries")
public record CountryApiProperties(
        @NotBlank String baseUrl, String apiKey, @NotNull Mode mode, String placeholderImageUrl) {
    public enum Mode {
        PRODUCTION,
        LOCAL
    }
}
