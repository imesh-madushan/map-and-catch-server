package com.uob.mapandcatch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties("mapandcatch.cors")
public record CorsProperties(List<String> allowedOrigins) {}
