package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.uob.mapandcatch.security.SessionCookie;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

/** The login token travels in an httpOnly cookie, and never in a response body. */
@IntegrationTest
@AutoConfigureMockMvc
// Many players sign in from the one test address, so the sign in limit is raised.
@TestPropertySource(properties = "mapandcatch.rate-limit.auth-per-minute=1000")
class CookieAuthTests {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    private record Signed(String username, String token, MockHttpServletResponse response) {}

    private Signed register() throws Exception {
        String username = "ck" + UUID.randomUUID().toString().substring(0, 8);
        MockHttpServletResponse response = mvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"displayName\":\"Cookie\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        return new Signed(username, AuthCookie.token(response), response);
    }

    private Cookie cookie(String token) {
        return new Cookie(SessionCookie.NAME, token);
    }

    private String setCookie(MockHttpServletResponse response) {
        return response.getHeaders("Set-Cookie").stream().filter(value -> value.startsWith(SessionCookie.NAME + "=")).findFirst().orElseThrow();
    }

    @Test
    void signingInSetsAnHttpOnlyCookieAndNeverReturnsTheTokenInTheBody() throws Exception {
        Signed signed = register();

        String header = setCookie(signed.response());
        assertTrue(header.contains("HttpOnly"), header);
        assertTrue(header.contains("SameSite=Lax"), header);
        assertTrue(header.contains("Path=/"), header);
        assertTrue(header.contains("Max-Age=604800"), "7 days: " + header);
        assertFalse(header.contains("Secure"), "the test settings do not ask for Secure: " + header);

        String body = signed.response().getContentAsString();
        assertFalse(body.contains("token"), body);
        assertTrue(body.contains("\"username\":\"" + signed.username() + "\""), body);

        mvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + signed.username() + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(header().exists("Set-Cookie"));
    }

    @Test
    void theCookieAloneSignsTheRequestIn() throws Exception {
        Signed signed = register();

        mvc.perform(get("/me").cookie(cookie(signed.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(signed.username()));
    }

    @Test
    void theAuthorizationHeaderStillWorksForApiClients() throws Exception {
        Signed signed = register();

        mvc.perform(get("/me").header("Authorization", "Bearer " + signed.token())).andExpect(status().isOk());
    }

    @Test
    void aBadCookieIsRefusedOnAProtectedCallButNeverBlocksSigningIn() throws Exception {
        Signed signed = register();

        mvc.perform(get("/me").cookie(cookie("not-a-token"))).andExpect(status().isUnauthorized());

        mvc.perform(post("/auth/login")
                        .cookie(cookie("not-a-token"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + signed.username() + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void loggingOutEndsTheSessionAndClearsTheCookie() throws Exception {
        Signed signed = register();

        MockHttpServletResponse response = mvc.perform(post("/auth/logout").cookie(cookie(signed.token())))
                .andExpect(status().isNoContent())
                .andReturn().getResponse();

        assertTrue(setCookie(response).contains("Max-Age=0"), setCookie(response));
        mvc.perform(get("/me").cookie(cookie(signed.token()))).andExpect(status().isUnauthorized());
        mvc.perform(get("/me").header("Authorization", "Bearer " + signed.token())).andExpect(status().isUnauthorized());
    }

    @Test
    void loggingOutWithAHeaderEndsThatSessionEvenIfAnotherCookieIsSent() throws Exception {
        Signed first = register();
        Signed second = register();

        mvc.perform(post("/auth/logout").header("Authorization", "Bearer " + second.token()).cookie(cookie(first.token())))
                .andExpect(status().isNoContent());

        mvc.perform(get("/me").header("Authorization", "Bearer " + second.token())).andExpect(status().isUnauthorized());
        mvc.perform(get("/me").header("Authorization", "Bearer " + first.token())).andExpect(status().isOk());
    }

    @Test
    void loggingOutAlwaysAnswersNoContentEvenWithoutAUsableCookie() throws Exception {
        mvc.perform(post("/auth/logout")).andExpect(status().isNoContent()).andExpect(header().exists("Set-Cookie"));
        mvc.perform(post("/auth/logout").cookie(cookie("not-a-token"))).andExpect(status().isNoContent());

        Signed signed = register();
        mvc.perform(post("/auth/logout").cookie(cookie(signed.token()))).andExpect(status().isNoContent());
        mvc.perform(post("/auth/logout").cookie(cookie(signed.token()))).andExpect(status().isNoContent());
    }

    @Test
    void signingOutThisSessionFromTheProfileClearsTheCookieToo() throws Exception {
        Signed signed = register();
        String sessionId = jdbc.queryForObject(
                "SELECT s.id FROM player_session s JOIN player p ON p.id = s.player_id WHERE p.username = ?", String.class, signed.username());

        MockHttpServletResponse response = mvc.perform(delete("/me/sessions/" + sessionId).cookie(cookie(signed.token())))
                .andExpect(status().isNoContent())
                .andReturn().getResponse();

        assertTrue(setCookie(response).contains("Max-Age=0"), setCookie(response));
    }

    @Test
    void changingThePasswordClearsTheCookie() throws Exception {
        Signed signed = register();
        jdbc.update(
                "UPDATE player_session SET created_at = created_at - interval '1 hour' WHERE player_id = (SELECT id FROM player WHERE username = ?)",
                signed.username());

        MockHttpServletResponse response = mvc.perform(put("/me/password")
                        .cookie(cookie(signed.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"password123\",\"newPassword\":\"another-pass-456\"}"))
                .andExpect(status().isNoContent())
                .andReturn().getResponse();

        assertTrue(setCookie(response).contains("Max-Age=0"), setCookie(response));
        mvc.perform(get("/me").cookie(cookie(signed.token()))).andExpect(status().isUnauthorized());
    }

    @Test
    void aStateChangingCallFromAnotherOriginIsRefusedEvenWithTheCookie() throws Exception {
        Signed signed = register();

        mvc.perform(post("/auth/logout").cookie(cookie(signed.token())).header("Origin", "https://evil.example"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/me").cookie(cookie(signed.token()))).andExpect(status().isOk());
    }

    @Test
    void theConfiguredFrontendMayCallWithCookies() throws Exception {
        Signed signed = register();

        mvc.perform(get("/me").cookie(cookie(signed.token())).header("Origin", "http://localhost:5173"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }
}
