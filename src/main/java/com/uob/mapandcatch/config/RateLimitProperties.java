package com.uob.mapandcatch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("mapandcatch.rate-limit")
public record RateLimitProperties(boolean enabled, int authPerMinute, int gamePerMinute, int accountPerMinute) {}
