package com.uob.mapandcatch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("mapandcatch.fish")
public record FishApiProperties(String baseUrl) {}
