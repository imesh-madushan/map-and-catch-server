package com.uob.mapandcatch.config;

import jakarta.validation.constraints.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** secure: send the cookie over HTTPS only. sameSite: Lax, Strict or None (None needs secure). */
@Validated
@ConfigurationProperties("mapandcatch.cookie")
public record CookieProperties(boolean secure, @Pattern(regexp = "Lax|Strict|None") String sameSite) {}
