package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.service.NotificationHub;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Optional;

class NotificationHubTests {
    private static final long PLAYER = 7;

    private final PlayerRepository players = mock(PlayerRepository.class);
    private final NotificationHub hub = new NotificationHub(players, JsonMapper.builder().build());
    private final Instant expires = Instant.now().plusSeconds(3600);

    @Test
    void aPlayerCanKeepFiveConnectionsOpenAndNoMore() {
        for (int open = 0; open < 5; open++) {
            hub.subscribe(PLAYER, "session-" + open, 0, expires);
        }

        ResponseStatusException error =
                assertThrows(ResponseStatusException.class, () -> hub.subscribe(PLAYER, "session-6", 0, expires));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, error.getStatusCode());
        assertEquals(5, hub.connectionCount(PLAYER));
    }

    @Test
    void otherPlayersHaveTheirOwnConnections() {
        for (int open = 0; open < 5; open++) {
            hub.subscribe(PLAYER, "session-" + open, 0, expires);
        }

        hub.subscribe(8, "other", 0, expires);

        assertEquals(1, hub.connectionCount(8));
    }

    @Test
    void sendingToAPlayerWithNoConnectionsDoesNothing() {
        hub.sendExcept(99, "session", "login", "anything");

        assertEquals(0, hub.connectionCount(99));
    }

    @Test
    void theHeartbeatClosesConnectionsOfAnEndedSession() {
        Player player = new Player("hub-test", "Hub Test", "hash");
        when(players.findById(PLAYER)).thenReturn(Optional.of(player));
        hub.subscribe(PLAYER, "before", 0, expires);

        hub.heartbeat();
        assertEquals(1, hub.connectionCount(PLAYER), "the session is still current");

        player.changePassword("new-hash");
        hub.heartbeat();
        assertEquals(0, hub.connectionCount(PLAYER), "a password change ends the old session's connection");
    }
}
