package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.jayway.jsonpath.JsonPath;
import com.uob.mapandcatch.client.CountryApiClient;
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

    @MockitoBean CountryApiClient countries;

    @BeforeEach
    void countries() {
        when(countries.countries()).thenReturn(AnswerFlow.COUNTRIES);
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
}
