package com.uob.mapandcatch.event;

/** A session was signed out, from the player's profile or by a password change. */
public record SessionRevoked(long playerId, String sessionId) {}
