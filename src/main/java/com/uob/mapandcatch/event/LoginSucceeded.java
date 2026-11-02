package com.uob.mapandcatch.event;

import java.time.Instant;

/**
 * Announced after a successful sign in. The code that signs the player in does not know who listens:
 * one listener keeps the sign in history, another warns the player's other open sessions.
 *
 * @param sessionId the id of the new session's token, so that session is not warned about itself
 */
public record LoginSucceeded(long playerId, String sessionId, String ip, String userAgent, Instant at) {}
