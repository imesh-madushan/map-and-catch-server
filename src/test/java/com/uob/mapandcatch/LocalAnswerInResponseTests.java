package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.jayway.jsonpath.JsonPath;
import com.uob.mapandcatch.client.country.CountryProvider;
import com.uob.mapandcatch.client.fish.FishProvider;
import com.uob.mapandcatch.client.fish.FishQuestion;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.service.AuthService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** In local mode the answer comes with the question, but only once the player pressed Ready. */
@IntegrationTest
@Transactional
@AutoConfigureMockMvc
@TestPropertySource(properties = "mapandcatch.environment=local")
class LocalAnswerInResponseTests {
    @Autowired MockMvc mvc;
    @Autowired AuthService auth;

    @MockitoBean CountryProvider countries;
    @MockitoBean FishProvider fish;

    @BeforeEach
    void countries() {
        when(countries.countries()).thenReturn(AnswerFlow.COUNTRIES);
        when(fish.fetch()).thenReturn(new FishQuestion("https://example.test/fish.png", 4, 2));
    }

    @Test
    void localModeSendsTheAnswerAfterReady() throws Exception {
        String token = auth.register(new ApiDtos.Register("local-answer", "Local", "password123")).token();

        String started = mvc.perform(post("/levels/1/start").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.question.answer").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long roundId = ((Number) JsonPath.read(started, "$.question.id")).longValue();

        String ready = mvc.perform(post("/game/rounds/" + roundId + "/ready").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.question.answer").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        String answer = JsonPath.read(ready, "$.question.answer");
        List<String> options = JsonPath.read(ready, "$.question.options");
        assertTrue(options.contains(answer));
        assertEquals(4, options.size());
    }

    @Test
    void localModeSendsTheFishCountsAfterReady() throws Exception {
        String token = auth.register(new ApiDtos.Register("local-fish", "Local", "password123")).token();

        // Level 1 offers the bonus after two correct answers.
        for (int round = 0; round < 2; round++) {
            String started = mvc.perform(post("/levels/1/start").header("Authorization", "Bearer " + token))
                    .andReturn().getResponse().getContentAsString();
            long roundId = ((Number) JsonPath.read(started, "$.question.id")).longValue();
            String ready = mvc.perform(post("/game/rounds/" + roundId + "/ready").header("Authorization", "Bearer " + token))
                    .andReturn().getResponse().getContentAsString();
            String answer = JsonPath.read(ready, "$.question.answer");
            mvc.perform(post("/game/answer")
                            .header("Authorization", "Bearer " + token)
                            .contentType("application/json")
                            .content("{\"roundId\":" + roundId + ",\"choice\":\"" + answer + "\",\"requestId\":\"r" + round + "\"}"))
                    .andExpect(jsonPath("$.correct").value(true));
        }

        String played = mvc.perform(post("/game/bonus/1/play").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.question.answer").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long fishId = ((Number) JsonPath.read(played, "$.question.id")).longValue();

        mvc.perform(post("/game/rounds/" + fishId + "/ready").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.question.answer").value("4 fish, 2 chest"));
    }
}
