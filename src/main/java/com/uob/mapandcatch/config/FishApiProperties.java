package com.uob.mapandcatch.config;

import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("mapandcatch.fish")
public record FishApiProperties(@NotBlank String baseUrl) {}
