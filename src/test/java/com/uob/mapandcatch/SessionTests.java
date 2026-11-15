package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.uob.mapandcatch.client.geo.GeoLocator;
import com.uob.mapandcatch.client.geo.Location;
import com.uob.mapandcatch.event.SessionRevoked;
import com.uob.mapandcatch.service.SessionService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/**
 * The signed in sessions of an account and signing them out. These tests are not wrapped in a transaction, because
 * the listeners run in the background. Every test uses its own player.
 */
// Many players sign in from the one test address, so the sign in limit is raised. The account limit stays as it is.
@IntegrationTest
@AutoConfigureMockMvc
@RecordApplicationEvents
@TestPropertySource(properties = "mapandcatch.rate-limit.auth-per-minute=1000")
class SessionTests {
    private static final String CHROME =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired SessionService sessions;
    @Autowired ApplicationEvents events;

    @MockitoBean GeoLocator geo;

    @BeforeEach
    void location() {
        when(geo.locate(anyString())).thenReturn(new Location("FR", "France", "Paris", "Ile-de-France", 48.85, 2.35));
    }

    private record Signed(String username, String token, String sessionId, long playerId) {}

    private Signed register() throws Exception {
        String username = "sess-" + UUID.randomUUID().toString().substring(0, 8);
        MockHttpServletResponse response = mvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"displayName\":\"Sess\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        return signed(username, response);
    }

    private Signed login(String username) throws Exception {
        MockHttpServletResponse response = mvc.perform(post("/auth/login")
                        .header("User-Agent", CHROME)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        return signed(username, response);
    }

    private Signed signed(String username, MockHttpServletResponse response) throws Exception {
        String body = response.getContentAsString();
        String token = AuthCookie.token(response);
        Number id = JsonPath.read(body, "$.playerId");
        String sessionId = sessionIdOf(token);
        return new Signed(username, token, sessionId, id.longValue());
    }

    private String sessionIdOf(String token) {
        String payload = new String(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        return JsonPath.read(payload, "$.jti");
    }

    private void makeOld(Signed session) {
        makeOlder(session, 60);
    }

    private void makeOlder(Signed session, int minutes) {
        jdbc.update("UPDATE player_session SET created_at = created_at - make_interval(mins => ?) WHERE id = ?", minutes, session.sessionId());
    }

    private ResultActions list(Signed as) throws Exception {
        return mvc.perform(get("/me/sessions").header("Authorization", "Bearer " + as.token()));
    }

    private ResultActions signOut(Signed as, String targetId, String password) throws Exception {
        var request = delete("/me/sessions/" + targetId).header("Authorization", "Bearer " + as.token());

        if (password != null) {
            request.contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + password + "\"}");
        }

        return mvc.perform(request);
    }

    private void assertWorks(Signed session) throws Exception {
        mvc.perform(get("/me").header("Authorization", "Bearer " + session.token())).andExpect(status().isOk());
    }

    private void assertSignedOut(Signed session) throws Exception {
        mvc.perform(get("/me").header("Authorization", "Bearer " + session.token())).andExpect(status().isUnauthorized());
    }

    @Test
    void everySignInIsASessionAndTheListMarksTheCurrentOne() throws Exception {
        Signed first = register();
        Signed second = login(first.username());

        list(second)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessions.length()").value(2))
                .andExpect(jsonPath("$.sessions[0].id").value(second.sessionId()))
                .andExpect(jsonPath("$.sessions[0].current").value(true))
                .andExpect(jsonPath("$.sessions[1].id").value(first.sessionId()))
                .andExpect(jsonPath("$.sessions[1].current").value(false))
                .andExpect(jsonPath("$.sessions[0].device").value("Chrome on Windows"))
                .andExpect(jsonPath("$.olderAllowedAt").isNotEmpty());
    }

    @Test
    void theListShowsWhereTheSessionSignedInFrom() throws Exception {
        Signed first = register();
        login(first.username());

        org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(5)).untilAsserted(() -> list(first)
                .andExpect(jsonPath("$.sessions[0].location").value("Paris, France")));
    }

    @Test
    void aSessionCanSignItselfOutWithoutAPassword() throws Exception {
        Signed only = register();

        signOut(only, only.sessionId(), null).andExpect(status().isNoContent());

        assertSignedOut(only);
        assertEquals(1, events.stream(SessionRevoked.class).filter(event -> event.sessionId().equals(only.sessionId())).count());
    }

    @Test
    void aSessionCanSignOutANewerOneAtOnce() throws Exception {
        Signed owner = register();
        makeOld(owner);
        Signed intruder = login(owner.username());

        signOut(owner, intruder.sessionId(), null).andExpect(status().isNoContent());

        assertSignedOut(intruder);
        assertWorks(owner);
    }

    @Test
    void signingOutAnOlderSessionNeedsAnOldEnoughSessionAndThePassword() throws Exception {
        Signed older = register();
        Signed newer = login(older.username());

        // Too new: even the right password is not enough yet.
        signOut(newer, older.sessionId(), "password123")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("minute")));
        assertWorks(older);

        makeOlder(older, 180);
        makeOld(newer);

        signOut(newer, older.sessionId(), null).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Password is incorrect"));
        signOut(newer, older.sessionId(), "wrong-password").andExpect(status().isForbidden());
        assertWorks(older);

        signOut(newer, older.sessionId(), "password123").andExpect(status().isNoContent());
        assertSignedOut(older);
        assertWorks(newer);
    }

    @Test
    void signingOutAllOtherSessionsKeepsTheCurrentOne() throws Exception {
        Signed first = register();
        Signed second = login(first.username());
        Signed third = login(first.username());
        makeOld(third);

        mvc.perform(delete("/me/sessions")
                        .header("Authorization", "Bearer " + third.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"nope-nope-nope\"}"))
                .andExpect(status().isForbidden());
        assertWorks(first);

        mvc.perform(delete("/me/sessions")
                        .header("Authorization", "Bearer " + third.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"password123\"}"))
                .andExpect(status().isNoContent());

        assertSignedOut(first);
        assertSignedOut(second);
        assertWorks(third);
    }

    @Test
    void someoneElsesSessionIsNotFound() throws Exception {
        Signed me = register();
        Signed other = register();

        signOut(me, other.sessionId(), "password123").andExpect(status().isNotFound());

        assertWorks(other);
    }

    @Test
    void anEndedSessionLeavesTheListAndCannotBeEndedAgain() throws Exception {
        Signed first = register();
        makeOld(first);
        Signed second = login(first.username());
        signOut(first, second.sessionId(), null).andExpect(status().isNoContent());

        list(first).andExpect(jsonPath("$.sessions.length()").value(1));
        signOut(first, second.sessionId(), null).andExpect(status().isNotFound());
    }

    @Test
    void anExpiredSessionStopsWorking() throws Exception {
        Signed only = register();
        assertWorks(only);

        jdbc.update("UPDATE player_session SET expires_at = now() - interval '1 minute' WHERE id = ?", only.sessionId());

        assertSignedOut(only);
    }

    @Test
    void aTokenWithoutASessionIsRejected() throws Exception {
        Signed only = register();

        jdbc.update("DELETE FROM player_session WHERE id = ?", only.sessionId());

        assertSignedOut(only);
    }

    @Test
    void lastSeenIsUpdatedAtMostEveryFewMinutes() throws Exception {
        Signed only = register();
        jdbc.update("UPDATE player_session SET last_seen_at = last_seen_at - interval '10 minutes' WHERE id = ?", only.sessionId());
        Timestamp stale = lastSeen(only);

        assertWorks(only);
        Timestamp first = lastSeen(only);
        assertTrue(first.after(stale), "an old value is refreshed");

        assertWorks(only);
        assertEquals(first, lastSeen(only), "a recent value is left alone");
    }

    private Timestamp lastSeen(Signed session) {
        return jdbc.queryForObject("SELECT last_seen_at FROM player_session WHERE id = ?", Timestamp.class, session.sessionId());
    }

    @Test
    void changingThePasswordNeedsAnOldEnoughSessionAndEndsEverySession() throws Exception {
        Signed first = register();
        Signed second = login(first.username());
        String change = "{\"currentPassword\":\"password123\",\"newPassword\":\"another-pass-456\"}";

        mvc.perform(put("/me/password").header("Authorization", "Bearer " + second.token()).contentType(MediaType.APPLICATION_JSON).content(change))
                .andExpect(status().isForbidden());
        assertWorks(second);

        makeOld(second);
        mvc.perform(put("/me/password").header("Authorization", "Bearer " + second.token()).contentType(MediaType.APPLICATION_JSON).content(change))
                .andExpect(status().isNoContent());

        assertSignedOut(first);
        assertSignedOut(second);
        Integer active = jdbc.queryForObject(
                "SELECT count(*) FROM player_session WHERE player_id = ? AND revoked_at IS NULL", Integer.class, first.playerId());
        assertEquals(0, active);
    }

    @Test
    void guessingThePasswordIsRateLimited() throws Exception {
        Signed older = register();
        Signed newer = login(older.username());
        makeOlder(older, 180);
        makeOld(newer);

        for (int attempt = 0; attempt < 5; attempt++) {
            signOut(newer, older.sessionId(), "wrong-" + attempt).andExpect(status().isForbidden());
        }

        signOut(newer, older.sessionId(), "password123")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        assertWorks(older);
    }

    @Test
    void oldEndedSessionsAreCleanedUp() throws Exception {
        Signed first = register();
        makeOld(first);
        Signed second = login(first.username());
        signOut(first, second.sessionId(), null).andExpect(status().isNoContent());
        jdbc.update("UPDATE player_session SET revoked_at = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(8 * 86400)), second.sessionId());

        sessions.removeOld();

        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM player_session WHERE id = ?", Integer.class, second.sessionId()));
        assertNotEquals(0, jdbc.queryForObject("SELECT count(*) FROM player_session WHERE id = ?", Integer.class, first.sessionId()));
        assertNotNull(first.token());
        assertFalse(first.sessionId().isBlank());
    }
}
