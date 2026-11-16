package com.uob.mapandcatch.service;

import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.repository.PlayerRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The open live connections of signed in players, kept in memory, so it works for one server. A player can have a
 * few at a time, one per open page. A connection ends when its token expires or the password is changed.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationHub {
    static final int MAX_CONNECTIONS_PER_PLAYER = 5;

    private record Connection(SseEmitter emitter, String sessionId, int tokenVersion) {}

    private final PlayerRepository players;
    private final ObjectMapper json;
    private final Map<Long, List<Connection>> connections = new ConcurrentHashMap<>();

    /**
     * Subscribes to the live stream of events for a player, with a token that is still valid.
     * The connection ends when the token expires or the password is changed.
     */
    public SseEmitter subscribe(long playerId, String sessionId, int tokenVersion, Instant tokenExpires) {
        List<Connection> mine = connections.computeIfAbsent(playerId, id -> new CopyOnWriteArrayList<>());

        synchronized (mine) {
            if (mine.size() >= MAX_CONNECTIONS_PER_PLAYER) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many open connections");
            }

            // The connection never outlives the token that opened it.
            long timeout = Math.max(1000, Duration.between(Instant.now(), tokenExpires).toMillis());
            Connection connection = new Connection(new SseEmitter(timeout), sessionId, tokenVersion);
            mine.add(connection);

            connection.emitter().onCompletion(() -> remove(playerId, connection));
            connection.emitter().onTimeout(() -> remove(playerId, connection));
            connection.emitter().onError(error -> remove(playerId, connection));
            send(playerId, connection, SseEmitter.event().name("ready").data("{}"));
            return connection.emitter();
        }
    }

    /**
     * Sends an event to every connection of the player except the one that belongs to the given session.
     */
    public void sendExcept(long playerId, String excludedSessionId, String name, Object data) {
        String body = json.writeValueAsString(data);

        for (Connection connection : connections.getOrDefault(playerId, List.of())) {
            if (!Objects.equals(excludedSessionId, connection.sessionId())) {
                send(playerId, connection, SseEmitter.event().name(name).data(body));
            }
        }
    }

    /**
     * Tells the connections of one session that it was signed out, then closes them.
     * */
    public void closeSession(long playerId, String sessionId, String name, Object data) {
        String body = json.writeValueAsString(data);

        for (Connection connection : connections.getOrDefault(playerId, List.of())) {
            if (Objects.equals(sessionId, connection.sessionId())) {
                send(playerId, connection, SseEmitter.event().name(name).data(body));
                remove(playerId, connection);
                connection.emitter().complete();
            }
        }
    }

    /**
     * Used only by tests, to check how many live streams a player has open.
     */
    public int connectionCount(long playerId) {
        return connections.getOrDefault(playerId, List.of()).size();
    }

    /**
     * Keeps idle connections alive for proxies, and closes the ones whose session ended with a password change.
     */
    @Scheduled(fixedDelay = 25000)
    public void heartbeat() {
        for (Map.Entry<Long, List<Connection>> entry : connections.entrySet()) {
            long playerId = entry.getKey();
            int current = players.findById(playerId).map(Player::getTokenVersion).orElse(-1);

            for (Connection connection : entry.getValue()) {
                if (connection.tokenVersion() != current) {
                    remove(playerId, connection);
                    connection.emitter().complete();
                }
                else {
                    send(playerId, connection, SseEmitter.event().comment("ping"));
                }
            }
        }
    }

    /**
     * Ends every open connection when the server shuts down, so it does not wait for them.
     */
    @EventListener(ContextClosedEvent.class)
    public void closeAll() {
        connections.values().forEach(mine -> mine.forEach(connection -> connection.emitter().complete()));
        connections.clear();
    }

    private void send(long playerId, Connection connection, SseEmitter.SseEventBuilder event) {
        try {
            connection.emitter().send(event);
        }
        catch (IOException | RuntimeException error) {
            remove(playerId, connection);
        }
    }

    private void remove(long playerId, Connection connection) {
        List<Connection> mine = connections.get(playerId);

        if (mine != null) {
            mine.remove(connection);
        }
    }
}
