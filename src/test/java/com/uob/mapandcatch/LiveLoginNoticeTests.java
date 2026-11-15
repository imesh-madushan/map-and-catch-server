package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.jayway.jsonpath.JsonPath;
import com.uob.mapandcatch.client.geo.GeoLocator;
import com.uob.mapandcatch.client.geo.Location;
import com.uob.mapandcatch.config.DatabaseBootstrapInitializer;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.event.LoginSucceeded;
import com.uob.mapandcatch.service.AuthService;
import com.uob.mapandcatch.service.NotificationHub;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/** Two sessions of one account over real HTTP: when one signs in, the other one hears about it at once. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@ContextConfiguration(initializers = DatabaseBootstrapInitializer.class)
class LiveLoginNoticeTests {
    @LocalServerPort int port;
    @Autowired ApplicationEventPublisher publisher;
    @Autowired AuthService auth;
    @Autowired NotificationHub hub;
    @Autowired JwtDecoder decoder;
    @Autowired JdbcTemplate jdbc;

    @MockitoBean GeoLocator geo;

    private final HttpClient http = HttpClient.newHttpClient();

    /** One open live connection: the lines the server sends are collected until it closes. */
    private static final class OpenStream {
        final BlockingQueue<String> lines = new LinkedBlockingQueue<>();
        final CountDownLatch closed = new CountDownLatch(1);

        String waitFor(Predicate<String> wanted, long millis) throws InterruptedException {
            long until = System.currentTimeMillis() + millis;

            while (System.currentTimeMillis() < until) {
                String line = lines.poll(100, TimeUnit.MILLISECONDS);

                if (line != null && wanted.test(line)) {
                    return line;
                }
            }

            return null;
        }
    }

    @BeforeEach
    void location() {
        when(geo.locate(anyString())).thenReturn(new Location("DE", "Germany", "Berlin", "Berlin", 52.52, 13.405));
    }

    @Test
    void aSignInIsPushedToTheOtherOpenSession() throws Exception {
        Account account = newAccount();
        OpenStream phone = open(account.firstToken);
        assertNotNull(phone.waitFor(line -> line.startsWith("event:ready"), 5000), "the stream opens");

        // The same player signs in on another device.
        HttpResponse<String> login = exchange("POST", "/auth/login", "{\"username\":\"" + account.username + "\",\"password\":\"password123\"}", null);
        assertNotNull(AuthCookie.token(login));

        assertNotNull(phone.waitFor(line -> line.startsWith("event:login"), 5000), "a login event arrives");
        String data = phone.waitFor(line -> line.startsWith("data:"), 5000);
        assertNotNull(data);
        assertTrue(data.contains("\"location\":\"Berlin, Germany\""), data);
        assertTrue(data.contains("\"countryCode\":\"DE\""), data);
        assertTrue(data.contains("\"latitude\":52.52"), data);
    }

    @Test
    void theSessionThatSignedInIsNotWarnedAboutItself() throws Exception {
        Account account = newAccount();
        // Signing in through the service, not the web address, announces nothing, so the streams start quiet.
        String secondToken = auth.login(new ApiDtos.Login(account.username, "password123")).token();
        String secondSession = decoder.decode(secondToken).getId();

        OpenStream first = open(account.firstToken);
        OpenStream second = open(secondToken);
        assertNotNull(first.waitFor(line -> line.startsWith("event:ready"), 5000));
        assertNotNull(second.waitFor(line -> line.startsWith("event:ready"), 5000));

        publisher.publishEvent(new LoginSucceeded(account.playerId, secondSession, "203.0.113.9", "Test", Instant.now()));

        assertNotNull(first.waitFor(line -> line.startsWith("event:login"), 5000), "the other session is warned");
        assertNull(second.waitFor(line -> line.startsWith("event:login"), 1500), "the new session is not");
    }

    @Test
    void aPasswordChangeClosesTheOpenConnection() throws Exception {
        Account account = newAccount();
        OpenStream phone = open(account.firstToken);
        assertNotNull(phone.waitFor(line -> line.startsWith("event:ready"), 5000));

        // A password change needs a session that is old enough.
        jdbc.update("UPDATE player_session SET created_at = created_at - interval '1 hour' WHERE player_id = ?", account.playerId);
        put("/me/password", "{\"currentPassword\":\"password123\",\"newPassword\":\"another-pass-456\"}", account.firstToken);
        hub.heartbeat();

        assertTrue(phone.closed.await(5, TimeUnit.SECONDS), "the old session's connection is closed");
    }

    @Test
    void signingASessionOutTellsItAndClosesItsConnection() throws Exception {
        Account account = newAccount();
        String secondToken = auth.login(new ApiDtos.Login(account.username, "password123")).token();
        String secondSession = decoder.decode(secondToken).getId();
        OpenStream stolen = open(secondToken);
        OpenStream mine = open(account.firstToken);
        assertNotNull(stolen.waitFor(line -> line.startsWith("event:ready"), 5000));
        assertNotNull(mine.waitFor(line -> line.startsWith("event:ready"), 5000));

        // The first session is older, so it may sign the newer one out at once.
        send("DELETE", "/me/sessions/" + secondSession, "", account.firstToken);

        assertNotNull(stolen.waitFor(line -> line.startsWith("event:signed-out"), 5000), "the signed out page is told");
        assertTrue(stolen.closed.await(5, TimeUnit.SECONDS), "its connection is closed");
        assertNull(mine.waitFor(line -> line.startsWith("event:signed-out"), 1000), "the other session is left alone");
    }

    private record Account(String username, long playerId, String firstToken) {}

    private Account newAccount() throws Exception {
        String username = "live-" + UUID.randomUUID().toString().substring(0, 8);
        HttpResponse<String> response = exchange(
                "POST",
                "/auth/register",
                "{\"username\":\"" + username + "\",\"displayName\":\"Live Tester\",\"password\":\"password123\"}",
                null);
        Number id = JsonPath.read(response.body(), "$.playerId");
        return new Account(username, id.longValue(), AuthCookie.token(response));
    }

    private OpenStream open(String token) {
        OpenStream stream = new OpenStream();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/me/events"))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "text/event-stream")
                .GET()
                .build();

        Thread.ofVirtual().start(() -> {
            try {
                HttpResponse<java.util.stream.Stream<String>> response = http.send(request, HttpResponse.BodyHandlers.ofLines());
                response.body().forEach(stream.lines::add);
            }
            catch (Exception ignored) {
                // The test only looks at what arrived and whether the connection ended.
            }
            finally {
                stream.closed.countDown();
            }
        });
        return stream;
    }

    private String post(String path, String body, String token) throws Exception {
        return send("POST", path, body, token);
    }

    private String put(String path, String body, String token) throws Exception {
        return send("PUT", path, body, token);
    }

    private String send(String method, String path, String body, String token) throws Exception {
        return exchange(method, path, body, token).body();
    }

    private HttpResponse<String> exchange(String method, String path, String body, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/120.0.0.0 Safari/537.36")
                .method(method, HttpRequest.BodyPublishers.ofString(body));

        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }

        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertTrue(response.statusCode() < 300, method + " " + path + " answered " + response.statusCode() + " " + response.body());
        return response;
    }
}
