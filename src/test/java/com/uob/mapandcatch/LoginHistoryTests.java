package com.uob.mapandcatch;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.uob.mapandcatch.client.GeoLocator;
import com.uob.mapandcatch.client.Location;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.LoginRecord;
import com.uob.mapandcatch.event.LoginSucceeded;
import com.uob.mapandcatch.repository.LoginRecordRepository;
import com.uob.mapandcatch.service.AuthService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The sign in event and its history listener. The listeners run in the background, so these tests are not wrapped
 * in a transaction and wait for the result.
 */
@IntegrationTest
@AutoConfigureMockMvc
@RecordApplicationEvents
class LoginHistoryTests {
    private static final String CHROME =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    @Autowired MockMvc mvc;
    @Autowired AuthService auth;
    @Autowired ApplicationEvents events;
    @Autowired LoginRecordRepository records;

    @MockitoBean GeoLocator geo;

    @BeforeEach
    void location() {
        when(geo.locate(anyString()))
                .thenReturn(new Location("US", "United States", "New York", "New York", 40.7128, -74.006));
    }

    @Test
    void aSignInIsAnnouncedOnceAndTheHistoryShowsWhereItCameFrom() throws Exception {
        String username = newPlayer();

        String token = login(username, "203.0.113.9");

        long playerId = playerId(token);
        assertEquals(1, events.stream(LoginSucceeded.class).filter(event -> event.playerId() == playerId).count());
        assertEquals(
                "203.0.113.9",
                events.stream(LoginSucceeded.class).filter(event -> event.playerId() == playerId).findFirst().orElseThrow().ip());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> mvc.perform(get("/me/logins").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].ip").value("203.0.113.9"))
                .andExpect(jsonPath("$[0].location").value("New York, United States"))
                .andExpect(jsonPath("$[0].countryCode").value("US"))
                .andExpect(jsonPath("$[0].latitude").value(40.7128))
                .andExpect(jsonPath("$[0].device").value("Chrome on Windows")));
    }

    @Test
    void onlyTheLatestTenSignInsAreKept() throws Exception {
        String username = newPlayer();
        long playerId = 0;

        for (int sign = 1; sign <= 12; sign++) {
            String ip = "203.0.113." + sign;
            playerId = playerId(login(username, ip));
            long id = playerId;
            await().atMost(Duration.ofSeconds(5)).until(() -> latestIps(id).contains(ip));
        }

        long id = playerId;
        Set<String> expected = Set.of(
                "203.0.113.3", "203.0.113.4", "203.0.113.5", "203.0.113.6", "203.0.113.7",
                "203.0.113.8", "203.0.113.9", "203.0.113.10", "203.0.113.11", "203.0.113.12");
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertEquals(expected, latestIps(id)));
    }

    @Test
    void aFailedSignInIsNotAnnouncedAndNoOneElseCanReadAHistory() throws Exception {
        String username = newPlayer();
        String stranger = auth.register(new ApiDtos.Register(newName(), "Stranger", "password123")).token();

        mvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());

        assertEquals(0, events.stream(LoginSucceeded.class).count());

        mvc.perform(get("/me/logins").header("Authorization", "Bearer " + stranger))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/me/logins")).andExpect(status().isUnauthorized());
    }

    @Test
    void theLiveStreamNeedsAValidTokenAndLimitsOpenConnections() throws Exception {
        String token = auth.register(new ApiDtos.Register(newName(), "Streamer", "password123")).token();

        mvc.perform(get("/me/events")).andExpect(status().isUnauthorized());
        mvc.perform(get("/me/events").header("Authorization", "Bearer not-a-token")).andExpect(status().isUnauthorized());

        for (int open = 0; open < 5; open++) {
            mvc.perform(get("/me/events").header("Authorization", "Bearer " + token)).andExpect(request().asyncStarted());
        }

        mvc.perform(get("/me/events").header("Authorization", "Bearer " + token)).andExpect(status().isTooManyRequests());
    }

    private Set<String> latestIps(long playerId) {
        List<LoginRecord> latest = records.findByPlayer_IdOrderByLoggedInAtDescIdDesc(playerId, PageRequest.of(0, 50));
        assertTrue(latest.size() <= 10, "never more than ten are kept");
        return latest.stream().map(LoginRecord::getIp).collect(Collectors.toSet());
    }

    private String login(String username, String ip) throws Exception {
        String body = mvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"password123\"}")
                        .header("User-Agent", CHROME)
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        }))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private long playerId(String token) {
        String payload = new String(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        return Long.parseLong(JsonPath.read(payload, "$.sub"));
    }

    private String newName() {
        return "hist-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private String newPlayer() {
        String username = newName();
        auth.register(new ApiDtos.Register(username, "History Tester", "password123"));
        return username;
    }
}
