package com.uob.mapandcatch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * authPerMinute: sign in and register, counted per client IP address.
 * gamePerMinute: calls under /game and /levels, counted per player.
 * accountPerMinute: password checks, counted per player.
 */
@ConfigurationProperties("mapandcatch.rate-limit")
public record RateLimitProperties(boolean enabled, int authPerMinute, int gamePerMinute, int accountPerMinute) {}
