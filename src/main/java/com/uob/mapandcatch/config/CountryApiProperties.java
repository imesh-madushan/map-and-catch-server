package com.uob.mapandcatch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("mapandcatch.countries")
public record CountryApiProperties(String baseUrl, String apiKey, Mode mode) {
    public enum Mode {
        PRODUCTION,
        LOCAL
    }
}
