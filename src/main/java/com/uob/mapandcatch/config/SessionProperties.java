package com.uob.mapandcatch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * coolingOffMinutes: how old a session must be before it may sign out older sessions or change the password.
 * lifetimeDays: how long a sign in lasts, for the token, the session and the cookie alike.
 */
@ConfigurationProperties("mapandcatch.sessions")
public record SessionProperties(int coolingOffMinutes, int lifetimeDays) {}
