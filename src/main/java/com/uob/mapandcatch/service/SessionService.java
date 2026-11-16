package com.uob.mapandcatch.service;

import com.uob.mapandcatch.config.SessionProperties;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.entity.PlayerSession;
import com.uob.mapandcatch.event.SessionRevoked;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.repository.PlayerSessionRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * The signed in sessions of players. A token works only while its session is active, so signing a session out
 * ends that token at once.
 *
 * Rules for signing out:
 * - a session can always sign itself out;
 * - a session can sign out a newer one at once ("this was not me"), because the owner is already here;
 * - signing out an older session, or all others, needs a session that is old enough and the player's password.
 *   This stops someone who only just got into the account from throwing the owner out of it.
 */
@Service
@RequiredArgsConstructor
public class SessionService {
    static final Duration TOUCH_EVERY = Duration.ofMinutes(5);
    private static final Duration KEEP_ENDED = Duration.ofDays(7);
    private static final int MAX_PASSWORD_BYTES = 72;

    private final PlayerSessionRepository sessions;
    private final PlayerRepository players;
    private final PasswordEncoder passwords;
    private final ApplicationEventPublisher events;
    private final SessionProperties properties;

    /**
     * Upon each new token issued, a session is created. The token's id is the session's id.
     * The session is active until it is revoked, or until it expires.
     */
    @Transactional
    public void start(String id, Player player, String ip, String device, Instant expires) {
        sessions.save(new PlayerSession(id, player, Instant.now(), expires, ip, device));
    }

    /**
     * Whether the token with this id and for this player may still be used.
     * Also notes that the session was seen, at most every few minutes.
     */
    @Transactional
    public boolean isActive(String id, long playerId) {
        Instant now = Instant.now();

        if (id == null || !sessions.isActive(id, playerId, now)) {
            return false;
        }

        sessions.touch(id, now, now.minus(TOUCH_EVERY));
        return true;
    }

    @Transactional
    public void setLocation(String id, String location) {
        sessions.setLocation(id, location);
    }

    /**
     * Lists the player's active sessions.
     */
    @Transactional(readOnly = true)
    public ApiDtos.SessionList list(long playerId, String currentId) {
        Instant now = Instant.now();
        List<ApiDtos.SessionView> views = sessions.findActive(playerId, now).stream()
                .map(session -> new ApiDtos.SessionView(
                        session.getId(),
                        session.getId().equals(currentId),
                        session.getDevice(),
                        session.getLocation().isBlank() ? "Unknown location" : session.getLocation(),
                        session.getIp(),
                        session.getCreatedAt(),
                        session.getLastSeenAt()))
                .toList();
        Instant olderAllowedAt = sessions.findById(currentId)
                .map(current -> current.getCreatedAt().plus(coolingOff()))
                .orElse(now);
        return new ApiDtos.SessionList(views, olderAllowedAt);
    }

    /**
     * On a login out the session is ended here.
     */
    @Transactional
    public void revoke(long playerId, String currentId, String targetId, String password) {
        Instant now = Instant.now();
        PlayerSession target = sessions.findByIdAndPlayer_Id(targetId, playerId)
                .filter(session -> session.isActive(now))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found"));
        PlayerSession current = currentSession(currentId, playerId);

        boolean itself = target.getId().equals(currentId);
        boolean newer = target.getCreatedAt().isAfter(current.getCreatedAt());

        if (!itself && !newer) {
            requireSeasoned(current, now);
            requirePassword(playerId, password);
        }

        end(target, now);
    }

    /**
     * Signs out every session of the player except the current one
     * But the current session must be old enough to do this
     */
    @Transactional
    public int revokeOthers(long playerId, String currentId, String password) {
        Instant now = Instant.now();
        PlayerSession current = currentSession(currentId, playerId);
        requireSeasoned(current, now);
        requirePassword(playerId, password);

        List<PlayerSession> others = sessions.findActive(playerId, now).stream()
                .filter(session -> !session.getId().equals(currentId))
                .toList();
        others.forEach(session -> end(session, now));
        return others.size();
    }

    /**
     * Signs out every session of the player after a password change. The session that made the change is not told,
     * because its page is already going to the sign in screen.
     */
    @Transactional
    public void revokeAll(long playerId, String changedFromId) {
        Instant now = Instant.now();

        for (PlayerSession session : sessions.findActive(playerId, now)) {
            session.end(now);

            if (!session.getId().equals(changedFromId)) {
                events.publishEvent(new SessionRevoked(playerId, session.getId()));
            }
        }
    }

    /** Fails unless the session is old enough to do something that affects the account's other sessions. */
    @Transactional(readOnly = true)
    public void requireSeasoned(String currentId, long playerId) {
        requireSeasoned(currentSession(currentId, playerId), Instant.now());
    }

    /**
     * Removes sessions that ended a long time ago, so the database does not grow without bound.
     * Scheduled to run every hour.
     */
    @Scheduled(cron = "0 17 * * * *")
    @Transactional
    public void removeOld() {
        sessions.deleteOlderThan(Instant.now().minus(KEEP_ENDED));
    }

    private Duration coolingOff() {
        return Duration.ofMinutes(properties.coolingOffMinutes());
    }

    private PlayerSession currentSession(String currentId, long playerId) {
        return sessions.findByIdAndPlayer_Id(currentId, playerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session is no longer valid"));
    }

    /**
     * Checks that the session is old enough to do something that affects the account's other sessions.
     */
    private void requireSeasoned(PlayerSession current, Instant now) {
        Instant allowedAt = current.getCreatedAt().plus(coolingOff());

        if (now.isBefore(allowedAt)) {
            long minutes = Math.max(1, (long) Math.ceil(Duration.between(now, allowedAt).toSeconds() / 60.0));
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You signed in here a moment ago. You can do this in " + minutes + " minute" + (minutes == 1 ? "" : "s") + ".");
        }
    }

    private void requirePassword(long playerId, String password) {
        Player player = players.findById(playerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));

        if (password == null
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES
                || !passwords.matches(password, player.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Password is incorrect");
        }
    }

    /**
     * Ends the specified session and publishes a session revoked event.
     * */
    private void end(PlayerSession session, Instant now) {
        session.end(now);
        events.publishEvent(new SessionRevoked(session.getPlayer().getId(), session.getId()));
    }
}
